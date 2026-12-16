package org.t1dy.prototype.share

import java.io.IOException
import java.time.Instant
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Facts about the unofficial Share API come from the pydexcom client
// (github.com/gagebenne/pydexcom, commit 3447aa0). Dexcom documents no
// third-party Share contract (SPEC.md, sources).

/** Share hosts. Accounts outside the US, Czechia included, use OUS. */
enum class Region(val baseUrl: String) {
    OUS("https://shareous1.dexcom.com/ShareWebServices/Services/"),
    US("https://share2.dexcom.com/ShareWebServices/Services/"),
}

data class HttpResponse(val status: Int, val body: String)

/** Sends one POST with a JSON body. Throws [IOException] on a network failure. */
fun interface Transport {
    fun post(endpoint: String, query: Map<String, String>, body: String): HttpResponse
}

enum class FailureKind {
    NETWORK,
    RATE_LIMITED,
    SESSION_EXPIRED,
    AUTH_FAILED,
    MAX_ATTEMPTS,
    SERVER,
    MALFORMED;

    /** The owner must act: the probe stops instead of retrying, so the account is not locked. */
    val needsOwner: Boolean get() = this == AUTH_FAILED || this == MAX_ATTEMPTS
}

/** Carries only the kind, the HTTP status and the Share error code: never a body, URL or ID. */
class ShareException(val kind: FailureKind, val status: Int? = null, val code: String? = null) :
    Exception("$kind status=$status code=$code")

/** The publisher account: the owner's own Dexcom login, not a follower's. */
class Credentials(val username: String, val password: String) {
    override fun toString(): String = "Credentials(redacted)"
}

class ShareClient(private val transport: Transport, private val credentials: Credentials) {
    private var accountId: String? = null
    private var sessionId: String? = null

    val hasSession: Boolean get() = sessionId != null

    /** Starts a session. Looks up the account ID once and reuses it for renewals. */
    fun login() {
        sessionId = null
        val account = accountId ?: requireId(
            call(
                AUTHENTICATE,
                emptyMap(),
                buildJsonObject {
                    put("accountName", credentials.username)
                    put("password", credentials.password)
                    put("applicationId", APPLICATION_ID)
                },
            ),
        )
        accountId = account
        sessionId = requireId(
            call(
                LOGIN,
                emptyMap(),
                buildJsonObject {
                    put("accountId", account)
                    put("password", credentials.password)
                    put("applicationId", APPLICATION_ID)
                },
            ),
        )
    }

    fun invalidateSession() {
        sessionId = null
    }

    /** Sample times of at most [maxCount] readings from the last [minutes], newest first. */
    fun readings(minutes: Int, maxCount: Int): List<Instant> {
        require(minutes in 1..MAX_MINUTES) { "minutes must be 1..$MAX_MINUTES" }
        require(maxCount in 1..MAX_COUNT) { "maxCount must be 1..$MAX_COUNT" }
        val session = sessionId ?: throw ShareException(FailureKind.SESSION_EXPIRED)
        val query = mapOf("sessionId" to session, "minutes" to "$minutes", "maxCount" to "$maxCount")
        return parseSampleTimes(call(READ, query, JsonObject(emptyMap())))
    }

    private fun call(endpoint: String, query: Map<String, String>, body: JsonObject): JsonElement {
        val response = try {
            transport.post(endpoint, query, body.toString())
        } catch (_: IOException) {
            throw ShareException(FailureKind.NETWORK)
        }
        if (response.status !in HTTP_OK_RANGE) {
            val failure = classify(response)
            // An account code wins over the status, so a lockout is never retried as a rate
            // limit. Any other 429 is a rate limit, so it never triggers a renewal.
            throw if (!failure.kind.needsOwner && response.status == HTTP_TOO_MANY_REQUESTS) {
                ShareException(FailureKind.RATE_LIMITED, response.status, failure.code)
            } else {
                failure
            }
        }
        return parse(response.body) ?: throw ShareException(FailureKind.MALFORMED, response.status)
    }

    companion object {
        const val APPLICATION_ID = "d89443d2-327c-4a6f-89e5-496bbb0317db"
        const val AUTHENTICATE = "General/AuthenticatePublisherAccount"
        const val LOGIN = "General/LoginPublisherAccountById"
        const val READ = "Publisher/ReadPublisherLatestGlucoseValues"
        const val MAX_MINUTES = 1440
        const val MAX_COUNT = 288
        private const val OTHER_CODE = "other"
        private val KNOWN_CODES = setOf(
            "SessionIdNotFound",
            "SessionNotValid",
            "AccountPasswordInvalid",
            "SSO_AuthenticateMaxAttemptsExceeded",
            "SSO_InternalError",
            "InvalidArgument",
        )
        private const val ZERO_ID = "00000000-0000-0000-0000-000000000000"
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private val HTTP_OK_RANGE = 200..299
        private val ID_PATTERN = Regex("^[0-9a-fA-F]{8}-([0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}$")
        private val DATE_PATTERN = Regex("""^Date\((-?\d+)([+-]\d{4})?\)$""")

        private fun parse(body: String): JsonElement? = try {
            Json.parseToJsonElement(body)
        } catch (_: SerializationException) {
            null
        }

        private fun classify(response: HttpResponse): ShareException {
            val error = parse(response.body) as? JsonObject
            val code = (error?.get("Code") as? JsonPrimitive)?.takeIf { it.isString }?.content
            val message = (error?.get("Message") as? JsonPrimitive)?.content.orEmpty()
            val kind = when {
                code == "SessionIdNotFound" || code == "SessionNotValid" -> FailureKind.SESSION_EXPIRED
                code == "AccountPasswordInvalid" -> FailureKind.AUTH_FAILED
                code == "SSO_AuthenticateMaxAttemptsExceeded" -> FailureKind.MAX_ATTEMPTS
                code == "SSO_InternalError" && message.contains("Cannot Authenticate") -> FailureKind.AUTH_FAILED
                else -> FailureKind.SERVER
            }
            // Only known codes are kept: an unknown one could echo a login or an ID.
            return ShareException(kind, response.status, code?.let { if (it in KNOWN_CODES) it else OTHER_CODE })
        }

        /** Share answers a failed login with the all-zero ID instead of an error. */
        private fun requireId(element: JsonElement): String {
            val id = (element as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?: throw ShareException(FailureKind.MALFORMED)
            if (id == ZERO_ID) throw ShareException(FailureKind.AUTH_FAILED)
            if (!ID_PATTERN.matches(id)) throw ShareException(FailureKind.MALFORMED)
            return id
        }

        /** Reads only the sample time ("DT", epoch milliseconds). The glucose value is never kept. */
        internal fun parseSampleTimes(element: JsonElement): List<Instant> {
            val readings = element as? JsonArray ?: throw ShareException(FailureKind.MALFORMED)
            return readings.map { reading ->
                val date = ((reading as? JsonObject)?.get("DT") as? JsonPrimitive)?.content
                val millis = date?.let { DATE_PATTERN.matchEntire(it) }?.groupValues?.get(1)?.toLongOrNull()
                    ?: throw ShareException(FailureKind.MALFORMED)
                Instant.ofEpochMilli(millis)
            }
        }
    }
}
