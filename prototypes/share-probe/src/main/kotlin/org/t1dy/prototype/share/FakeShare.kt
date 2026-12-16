package org.t1dy.prototype.share

import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** A clock that jumps instead of sleeping, for the fake mode and the tests. */
class VirtualClock(var current: Instant) : Clock {
    override fun now(): Instant = current

    override fun sleepUntil(time: Instant) {
        if (time > current) current = time
    }
}

/**
 * A synthetic Share server (C-002): one sample every 5 minutes, each visible
 * after an upload delay, with missing samples and sessions that expire. The
 * glucose value is a constant: the probe ignores it.
 */
class FakeShare(
    private val clock: Clock,
    private val firstSample: Instant,
    private val username: String = "fake-user",
    private val password: String = "fake-password",
    private val sessionLifetime: Duration = Duration.ofHours(24),
    private val uploadDelay: (index: Long) -> Duration = { Duration.ofMinutes(2) },
    private val missing: Set<Long> = emptySet(),
) : Transport {
    val requests = mutableListOf<Pair<Instant, String>>()

    /** Responses to send instead of the normal answer, in order, one per request. */
    val scripted = ArrayDeque<HttpResponse>()

    private val accountId = UUID.nameUUIDFromBytes(username.toByteArray()).toString()
    private val sessions = HashMap<String, Instant>()

    override fun post(endpoint: String, query: Map<String, String>, body: String): HttpResponse {
        requests += clock.now() to endpoint
        scripted.removeFirstOrNull()?.let { return it }
        val request = Json.parseToJsonElement(body).jsonObject
        fun field(name: String) = (request[name] as? JsonPrimitive)?.content
        return when (endpoint) {
            ShareClient.AUTHENTICATE ->
                if (field("accountName") == username && field("password") == password) ok("\"$accountId\"") else badPassword()
            ShareClient.LOGIN ->
                if (field("accountId") == accountId && field("password") == password) {
                    val session = UUID.randomUUID().toString()
                    sessions[session] = clock.now()
                    ok("\"$session\"")
                } else {
                    badPassword()
                }
            ShareClient.READ -> read(query)
            else -> HttpResponse(NOT_FOUND, "")
        }
    }

    private fun read(query: Map<String, String>): HttpResponse {
        val created = sessions[query["sessionId"]]
            ?: return HttpResponse(SERVER_ERROR, """{"Code":"SessionIdNotFound","Message":"fake"}""")
        val now = clock.now()
        if (Duration.between(created, now) > sessionLifetime) {
            return HttpResponse(SERVER_ERROR, """{"Code":"SessionNotValid","Message":"fake"}""")
        }
        val from = now.minus(Duration.ofMinutes(query.getValue("minutes").toLong()))
        val maxCount = query.getValue("maxCount").toInt()
        val newest = Duration.between(firstSample, now).toMinutes() / SAMPLE_MINUTES
        val readings = (newest downTo 0L)
            .asSequence()
            .filter { it !in missing }
            .map { it to firstSample.plus(Duration.ofMinutes(it * SAMPLE_MINUTES)) }
            .filter { (index, time) -> !time.plus(uploadDelay(index)).isAfter(now) }
            .takeWhile { (_, time) -> time > from }
            .take(maxCount)
            .map { (_, time) ->
                val date = "Date(${time.toEpochMilli()})"
                buildJsonObject {
                    put("WT", date)
                    put("ST", date)
                    put("DT", "Date(${time.toEpochMilli()}+0100)")
                    put("Value", FAKE_VALUE)
                    put("Trend", "Flat")
                }
            }
            .toList()
        return ok(JsonArray(readings).toString())
    }

    private companion object {
        const val SAMPLE_MINUTES = 5L
        const val FAKE_VALUE = 100
        const val NOT_FOUND = 404
        const val SERVER_ERROR = 500
        fun ok(body: String) = HttpResponse(200, body)
        fun badPassword() = HttpResponse(SERVER_ERROR, """{"Code":"AccountPasswordInvalid","Message":"fake"}""")
    }
}
