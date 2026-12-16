package org.t1dy.prototype.background

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The phone's state when an attempt starts. */
data class DeviceState(
    val elapsedMs: Long,
    val idle: Boolean,
    val lightIdle: Boolean,
    val interactive: Boolean,
    val batteryPercent: Int,
    val plugged: Boolean,
    val bootCount: Int,
    val network: Boolean,
)

/**
 * The JSON Lines records of the attempt log. They hold times, states and
 * failure kinds only: no glucose value and no credential.
 */
object Records {
    fun start(timeMs: Long, strategy: Strategy, schedule: Schedule, source: String): JsonObject = buildJsonObject {
        put("event", "start")
        put("time", timeMs)
        put("strategy", strategy.name)
        put("startMs", schedule.startMs)
        put("intervalMs", schedule.intervalMs)
        put("source", source)
    }

    fun attempt(slot: Long, plannedMs: Long, timeMs: Long, state: DeviceState): JsonObject = buildJsonObject {
        put("event", "attempt")
        put("slot", slot)
        put("planned", plannedMs)
        put("time", timeMs)
        put("elapsed", state.elapsedMs)
        put("idle", state.idle)
        put("lightIdle", state.lightIdle)
        put("interactive", state.interactive)
        put("battery", state.batteryPercent)
        put("plugged", state.plugged)
        put("bootCount", state.bootCount)
        put("network", state.network)
    }

    fun result(slot: Long, timeMs: Long, ok: Boolean, kind: String, durationMs: Long): JsonObject = buildJsonObject {
        put("event", "result")
        put("slot", slot)
        put("time", timeMs)
        put("ok", ok)
        put("kind", kind)
        put("durationMs", durationMs)
    }

    fun boot(timeMs: Long, elapsedMs: Long, bootCount: Int): JsonObject = buildJsonObject {
        put("event", "boot")
        put("time", timeMs)
        put("elapsed", elapsedMs)
        put("bootCount", bootCount)
    }

    /** A strategy could not schedule or start, for example a missing exact-alarm permission. */
    fun failure(timeMs: Long, kind: String): JsonObject = buildJsonObject {
        put("event", "failure")
        put("time", timeMs)
        put("kind", kind)
    }

    fun stop(timeMs: Long): JsonObject = buildJsonObject {
        put("event", "stop")
        put("time", timeMs)
    }
}

/** The state that decides whether an alert step can sound in Do Not Disturb. */
data class AlertState(
    val interruptionFilter: Int,
    val policyAccess: Boolean,
    val channelBypassDnd: Boolean,
    val fullScreenIntent: Boolean,
    val alarmVolume: Int,
)

/** The alert check: minutes from the scenario start (Q5, AC-006). The last step of a critical scenario is escalated. */
object AlertPlan {
    val steps: Map<String, List<Long>> = mapOf(
        "low" to listOf(0L),
        "urgent_low" to listOf(0L, 5L, 10L),
        "stale" to listOf(20L, 35L, 50L),
    )

    fun escalated(scenario: String, step: Int): Boolean = scenario != "low" && step == steps.getValue(scenario).lastIndex
}

object AlertRecords {
    fun step(scenario: String, step: Int, plannedMs: Long, timeMs: Long, escalated: Boolean, state: AlertState): JsonObject =
        buildJsonObject {
            put("event", "alert")
            put("scenario", scenario)
            put("step", step)
            put("planned", plannedMs)
            put("time", timeMs)
            put("escalated", escalated)
            put("interruptionFilter", state.interruptionFilter)
            put("policyAccess", state.policyAccess)
            put("channelBypassDnd", state.channelBypassDnd)
            put("fullScreenIntent", state.fullScreenIntent)
            put("alarmVolume", state.alarmVolume)
        }

    fun start(scenario: String, timeMs: Long, minuteMs: Long): JsonObject = buildJsonObject {
        put("event", "alert_start")
        put("scenario", scenario)
        put("time", timeMs)
        put("minuteMs", minuteMs)
    }

    fun ack(scenario: String, timeMs: Long): JsonObject = buildJsonObject {
        put("event", "ack")
        put("scenario", scenario)
        put("time", timeMs)
    }
}
