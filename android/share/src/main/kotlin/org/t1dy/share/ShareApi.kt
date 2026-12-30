package org.t1dy.share

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import org.t1dy.core.MilligramsPerDeciliter
import org.t1dy.core.SourceResult
import org.t1dy.core.SourceSample
import org.t1dy.core.Trend
import java.io.IOException
import java.time.Duration
import java.time.Instant

internal enum class ShareProblem {
    WRONG_LOGIN,
    LOCKED,
    SESSION_ENDED,
    BUSY,
    SERVER,
    NO_ANSWER,
    ;

    /** Sending the same login again would fail again and could lock the account. */
    val isAboutLogin: Boolean get() = this == WRONG_LOGIN || this == LOCKED
}

/** Has only the kind of the problem: never an answer, an address or an ID. */
internal class ShareException(
    val problem: ShareProblem,
) : Exception(problem.name)

/**
 * The requests of the unofficial Share API. Dexcom has no contract for them; the facts come
 * from the pydexcom client (github.com/gagebenne/pydexcom, commit 3447aa0) and the P1 record.
 */
internal class ShareApi(
    private val transport: Transport,
) {
    suspend fun findAccount(credentials: Credentials): String =
        id(
            call(
                "General/AuthenticatePublisherAccount",
                buildJsonObject {
                    put("accountName", credentials.username)
                    put("password", credentials.password)
                    put("applicationId", APPLICATION_ID)
                },
            ).content,
        )

    suspend fun startSession(
        accountId: String,
        password: String,
    ): String =
        id(
            call(
                "General/LoginPublisherAccountById",
                buildJsonObject {
                    put("accountId", accountId)
                    put("password", password)
                    put("applicationId", APPLICATION_ID)
                },
            ).content,
        )

    suspend fun readings(
        sessionId: String,
        window: Duration,
    ): SourceResult.Samples {
        val minutes = window.toMinutes()
        val query =
            mapOf(
                "sessionId" to sessionId,
                "minutes" to "$minutes",
                // One more than the window has, because both ends can have a reading.
                "maxCount" to "${minutes / MINUTES_PER_READING + 1}",
            )
        val answer = call("Publisher/ReadPublisherLatestGlucoseValues", JsonObject(emptyMap()), query)
        val entries = answer.content as? JsonArray ?: throw ShareException(ShareProblem.SERVER)
        val samples = entries.mapNotNull(::sample)
        // Entries without a value are left out, but an answer with only such entries is a changed API.
        if (samples.isEmpty() && entries.isNotEmpty()) throw ShareException(ShareProblem.SERVER)
        return SourceResult.Samples(samples, answer.date)
    }

    private class Answer(
        val content: JsonElement,
        val date: Instant?,
    )

    private suspend fun call(
        endpoint: String,
        body: JsonObject,
        query: Map<String, String> = emptyMap(),
    ): Answer {
        val answer =
            try {
                transport.post(endpoint, query, body.toString())
            } catch (_: IOException) {
                throw ShareException(ShareProblem.NO_ANSWER)
            }
        val content = parse(answer.body)
        if (answer.status !in SUCCESS) throw ShareException(problem(answer.status, content as? JsonObject))
        return Answer(content ?: throw ShareException(ShareProblem.SERVER), answer.date)
    }

    private fun parse(body: String): JsonElement? =
        try {
            Json.parseToJsonElement(body)
        } catch (_: SerializationException) {
            null
        }

    private fun problem(
        status: Int,
        error: JsonObject?,
    ): ShareProblem {
        val code = error?.text("Code")
        val cannotLogIn = code == "SSO_InternalError" && error.text("Message").orEmpty().contains("Cannot Authenticate")
        return when {
            // A login problem wins over the status, so a locked account never counts as a busy server.
            code == "SSO_AuthenticateMaxAttemptsExceeded" -> ShareProblem.LOCKED

            code == "AccountPasswordInvalid" || cannotLogIn -> ShareProblem.WRONG_LOGIN

            status == TOO_MANY_REQUESTS -> ShareProblem.BUSY

            code == "SessionIdNotFound" || code == "SessionNotValid" -> ShareProblem.SESSION_ENDED

            else -> ShareProblem.SERVER
        }
    }

    /** Share answers a failed login with the all-zero ID instead of an error. */
    private fun id(answer: JsonElement): String {
        val id = (answer as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (id == NOBODY) throw ShareException(ShareProblem.WRONG_LOGIN)
        if (id == null || !ID_PATTERN.matches(id)) throw ShareException(ShareProblem.SERVER)
        return id
    }

    private fun sample(entry: JsonElement): SourceSample? {
        val fields = entry as? JsonObject ?: return null
        val value = (fields["Value"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 } ?: return null
        return SourceSample(time(fields.text("DT")), MilligramsPerDeciliter(value), trend(fields.text("Trend")))
    }

    private fun time(text: String?): Instant? =
        text
            ?.let(DATE_PATTERN::matchEntire)
            ?.groupValues
            ?.get(1)
            ?.toLongOrNull()
            ?.let(Instant::ofEpochMilli)

    private fun trend(name: String?): Trend =
        when (name) {
            "DoubleUp" -> Trend.DOUBLE_UP
            "SingleUp" -> Trend.SINGLE_UP
            "FortyFiveUp" -> Trend.FORTY_FIVE_UP
            "Flat" -> Trend.FLAT
            "FortyFiveDown" -> Trend.FORTY_FIVE_DOWN
            "SingleDown" -> Trend.SINGLE_DOWN
            "DoubleDown" -> Trend.DOUBLE_DOWN
            else -> Trend.UNKNOWN
        }

    private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

    private companion object {
        /** Names the Dexcom app to Share. It is the same for everybody and not a secret. */
        const val APPLICATION_ID = "d89443d2-327c-4a6f-89e5-496bbb0317db"
        const val NOBODY = "00000000-0000-0000-0000-000000000000"
        const val MINUTES_PER_READING = 5
        const val TOO_MANY_REQUESTS = 429
        val SUCCESS = 200..299
        val ID_PATTERN = Regex("[0-9a-fA-F]{8}-([0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}")
        val DATE_PATTERN = Regex("""Date\((-?\d+)([+-]\d{4})?\)""")
    }
}
