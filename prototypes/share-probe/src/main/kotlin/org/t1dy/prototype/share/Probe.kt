package org.t1dy.prototype.share

import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

interface Clock {
    fun now(): Instant
    fun sleepUntil(time: Instant)
}

object SystemClock : Clock {
    override fun now(): Instant = Instant.now()

    override fun sleepUntil(time: Instant) {
        while (true) {
            val wait = time.toEpochMilli() - System.currentTimeMillis()
            if (wait <= 0) return
            Thread.sleep(wait)
        }
    }
}

/** Ends the run because only the owner can fix the cause, for example a wrong password. */
class OwnerActionNeeded(val kind: FailureKind) : Exception("owner action needed: $kind")

/**
 * Runs the P1 plan against Share and logs each request. Load stays bounded:
 * one latest-reading poll per 5-minute slot, one gap request, one reference
 * request. After an expired session it logs in again once and repeats that
 * one read. It never retries anything else, and it stops at an
 * authentication failure, so the account is not locked.
 */
class Probe(
    private val client: ShareClient,
    private val log: EventLog,
    private val clock: Clock,
    private val requestedPlan: RunPlan,
) {
    /**
     * Returns 0 when the run is complete, [EXIT_OWNER] when the owner must
     * act. After such a stop it refuses to start until the owner confirms the
     * fix with [ownerFixed], so a restart policy cannot lock the account.
     */
    fun run(ownerFixed: Boolean = false): Int {
        val history = log.read()
        val stopped = history.lastOrNull { it.type == "stop" || it.type == "start" }?.type == "stop"
        if (stopped && !ownerFixed) return EXIT_OWNER
        val plan = history.firstOrNull { it.type == "run" }?.let(::planOf) ?: requestedPlan.also { log.append(runEvent(it)) }
        val resumed = history.any { it.type == "start" }
        log.append(event("start") { put("resumed", resumed) })
        pendingSession = when {
            stopped -> "renewal" to false
            resumed -> "restart" to true
            else -> "start" to true
        }
        return try {
            var gapDone = history.any { it.type == "request" && it.string("request") == "gap" }
            for (slot in plan.pollTimes().filter { it >= clock.now() }) {
                clock.sleepUntil(slot)
                if (!gapDone && slot >= plan.pauseEnd) {
                    read("gap", plan.gapMinutes(clock.now()), ShareClient.MAX_COUNT)
                    gapDone = true
                }
                read("poll", RunPlan.POLL_MINUTES, RunPlan.POLL_MAX_COUNT)
            }
            if (history.none { it.type == "request" && it.string("request") == "reference" }) {
                clock.sleepUntil(plan.runEnd)
                read("reference", ShareClient.MAX_MINUTES, ShareClient.MAX_COUNT)
            }
            log.append(event("end") {})
            0
        } catch (stop: OwnerActionNeeded) {
            log.append(event("stop") { put("reason", stop.kind.name) })
            EXIT_OWNER
        }
    }

    /** The kind and the automatic flag of the next successful login. */
    private var pendingSession: Pair<String, Boolean> = "start" to true

    /** Logs in when there is no session. False when the login failed; the slot is then skipped. */
    private fun ensureSession(request: String): Boolean {
        if (client.hasSession) return true
        try {
            client.login()
        } catch (failure: ShareException) {
            log.append(failureEvent("login", failure))
            if (failure.kind.needsOwner) throw OwnerActionNeeded(failure.kind)
            log.append(event("skipped") { put("request", request) })
            return false
        }
        val (kind, automatic) = pendingSession
        log.append(event("session") {
            put("kind", kind)
            put("automatic", automatic)
        })
        pendingSession = "renewal" to true
        return true
    }

    private fun read(request: String, minutes: Int, maxCount: Int) {
        if (!ensureSession(request)) return
        if (attempt(request, minutes, maxCount) == FailureKind.SESSION_EXPIRED) {
            // One renewal and one repeat of the same read: the poll of this slot.
            client.invalidateSession()
            if (ensureSession(request)) attempt(request, minutes, maxCount)
        }
    }

    /** Sends one read and logs it. Returns the failure kind, or null on success. */
    private fun attempt(request: String, minutes: Int, maxCount: Int): FailureKind? =
        try {
            logSamples(request, client.readings(minutes, maxCount))
            null
        } catch (failure: ShareException) {
            log.append(failureEvent(request, failure))
            if (failure.kind.needsOwner) throw OwnerActionNeeded(failure.kind)
            failure.kind
        }

    private fun logSamples(request: String, samples: List<Instant>) {
        log.append(event("request") {
            put("request", request)
            put("ok", true)
            put("samples", JsonArray(samples.map { JsonPrimitive(it.toEpochMilli()) }))
        })
    }

    private fun failureEvent(request: String, failure: ShareException): JsonObject = event("request") {
        put("request", request)
        put("ok", false)
        put("failure", failure.kind.name)
        failure.status?.let { put("status", it) }
        failure.code?.let { put("code", it) }
    }

    private fun event(type: String, fields: JsonObjectBuilder.() -> Unit): JsonObject =
        buildJsonObject {
            put("type", type)
            put("at", clock.now().toEpochMilli())
            fields()
        }

    private fun runEvent(plan: RunPlan): JsonObject = event("run") {
        put("runStart", plan.runStart.toEpochMilli())
        put("runEnd", plan.runEnd.toEpochMilli())
        put("pauseStart", plan.pauseStart.toEpochMilli())
        put("pauseEnd", plan.pauseEnd.toEpochMilli())
        put("pollMinutes", RunPlan.POLL_MINUTES)
        put("pollMaxCount", RunPlan.POLL_MAX_COUNT)
    }

    companion object {
        const val EXIT_OWNER = 3

        fun planOf(run: JsonObject): RunPlan = RunPlan(
            run.instant("runStart"),
            run.instant("runEnd"),
            run.instant("pauseStart"),
            run.instant("pauseEnd"),
        )
    }
}

internal val JsonObject.type: String? get() = string("type")

internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonObject.instant(key: String): Instant = Instant.ofEpochMilli((this[key] as JsonPrimitive).long)
