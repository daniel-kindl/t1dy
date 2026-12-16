package org.t1dy.prototype.background

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** A slot is on time when its attempt starts at most 2 minutes after the planned time. */
const val ON_TIME_MS = 2 * 60_000L

/** Clock jitter allowed before the planned time. */
const val EARLY_TOLERANCE_MS = 5_000L

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val PROCEED_ON_TIME = 0.95
private const val PROCEED_GAP_MS = 10 * MINUTE_MS
private const val STOP_GAP_MS = 20 * MINUTE_MS
private const val PROCEED_BATTERY_PERCENT_PER_DAY = 3.0
private const val RUN_HOURS = 72L

/** The app's battery use since the last `batterystats --reset`, from `dumpsys batterystats`. */
data class BatteryUse(val capacityMah: Double, val appMah: Double) {
    companion object {
        private val capacity = Regex("""^\s*Capacity: ([0-9.]+)""", RegexOption.MULTILINE)

        /** Null when the dump has no capacity or no line for [uid], for example `u0a217`. */
        fun parse(dump: String, uid: String): BatteryUse? {
            val total = capacity.find(dump)?.groupValues?.get(1)?.toDouble() ?: return null
            val app = Regex("""^\s*UID ${Regex.escape(uid)}: ([0-9.]+)""", RegexOption.MULTILINE)
                .find(dump)?.groupValues?.get(1)?.toDouble() ?: return null
            return BatteryUse(total, app)
        }
    }
}

/** The P2 figures of one strategy run: the records after the last start. */
data class Summary(
    val strategy: Strategy,
    val startMs: Long,
    val endMs: Long,
    val stopped: Boolean,
    /** True when attempts after the phone was plugged in at the end were cut off. */
    val pluggedCutoff: Boolean,
    val slots: Long,
    val onTimeSlots: Long,
    val missingSlots: Long,
    val duplicateAttempts: Int,
    val successes: Int,
    val resultKinds: Map<String, Int>,
    val failureKinds: Map<String, Int>,
    val longestGapMs: Long,
    val reboots: Int,
    val rebootsResumed: Boolean,
    val longestRebootRecoveryMs: Long?,
    val attempts: Int,
    val idleAttempts: Int,
    val lightIdleAttempts: Int,
    val interactiveAttempts: Int,
    val pluggedAttempts: Int,
    val batteryLevels: Pair<Int, Int>?,
    val batteryPercentPerDay: Double?,
    val meetsProceed: Boolean,
    val underStopGap: Boolean,
    val reasons: List<String>,
) {
    val hours: Double get() = (endMs - startMs).toDouble() / HOUR_MS
    val onTimeShare: Double get() = if (slots == 0L) 0.0 else onTimeSlots.toDouble() / slots

    fun render(): String = buildString {
        appendLine("strategy: $strategy")
        appendLine("meets the proceed thresholds: $meetsProceed; longest gap under 20 min: $underStopGap")
        reasons.forEach { appendLine("  - $it") }
        appendLine("run: ${"%.2f".format(hours)} h, ended by a stop record: $stopped, cut off at the plug-in: $pluggedCutoff")
        appendLine(
            "slots: $slots, on time $onTimeSlots (${"%.2f".format(onTimeShare * 100)} %), " +
                "missing $missingSlots, duplicate attempts $duplicateAttempts",
        )
        appendLine("successful fetches: $successes; results by kind: ${resultKinds.toSortedMap()}")
        appendLine("longest gap: ${minutes(longestGapMs)}")
        appendLine(
            "reboots: $reboots, all resumed without user action: $rebootsResumed, " +
                "longest boot to first fetch: ${longestRebootRecoveryMs?.let(::minutes) ?: "n/a"}",
        )
        appendLine(
            "attempts: $attempts, in deep idle $idleAttempts, in light idle $lightIdleAttempts, " +
                "screen on $interactiveAttempts, plugged $pluggedAttempts",
        )
        appendLine("strategy failures: ${failureKinds.toSortedMap()}")
        appendLine("battery level first and last attempt: ${batteryLevels?.let { "${it.first} % to ${it.second} %" } ?: "n/a"}")
        appendLine("app battery use: ${batteryPercentPerDay?.let { "%.3f %% a day".format(it) } ?: "not measured"}")
    }

    companion object {
        fun of(all: List<JsonObject>, battery: BatteryUse? = null, endMs: Long? = null): Summary {
            val startIndex = all.indexOfLast { it.event == "start" }
            require(startIndex >= 0) { "the log has no start record" }
            val start = all[startIndex]
            val records = all.drop(startIndex + 1)
            val schedule = Schedule(start.long("startMs"), start.long("intervalMs"))
            val stop = records.firstOrNull { it.event == "stop" }
            val recordedEnd = endMs ?: stop?.long("time") ?: records.maxOfOrNull { it.long("time") } ?: schedule.startMs
            // Plugging the phone in to collect can release a deferred attempt before the stop
            // record. The run ends when the first such trailing attempt ran (the plug-in), so the
            // slots it was deferred over still count as missing.
            val ordered = records.filter { it.event == "attempt" && it.long("time") < recordedEnd }
            val lastUnplugged = ordered.indexOfLast { !it.bool("plugged") }
            val trailingPlugged = if (lastUnplugged >= 0) ordered.drop(lastUnplugged + 1) else emptyList()
            val end = trailingPlugged.firstOrNull()?.long("time") ?: recordedEnd
            val inRun = records.filter { it.long("time") < end }

            val attempts = inRun.filter { it.event == "attempt" }
            val firstAttempts = attempts.groupBy { it.long("slot") }.mapValues { (_, list) -> list.first() }
            val slots = schedule.slotsUntil(end)
            val onTime = (0 until slots).count { slot ->
                val attempt = firstAttempts[slot] ?: return@count false
                val late = attempt.long("time") - schedule.plannedAt(slot)
                late in -EARLY_TOLERANCE_MS..ON_TIME_MS
            }.toLong()
            val missing = (0 until slots).count { it !in firstAttempts }.toLong()

            val results = inRun.filter { it.event == "result" }
            val successTimes = results.filter { it.bool("ok") }.map { it.long("time") }.sorted()
            val points = listOf(schedule.startMs) + successTimes + end
            val longestGap = points.zipWithNext { a, b -> b - a }.max()

            val boots = inRun.filter { it.event == "boot" }.map { it.long("time") }
            // Each reboot needs its own successful fetch before the next reboot or the run end.
            val recoveries = boots.mapIndexed { index, boot ->
                val until = boots.getOrNull(index + 1) ?: end
                successTimes.firstOrNull { it > boot && it < until }?.minus(boot)
            }
            val failures = inRun.filter { it.event == "failure" }.groupingBy { it.string("kind") }.eachCount()
            val resumed = boots.isNotEmpty() && recoveries.all { it != null }

            val levels = attempts.map { it.long("battery").toInt() }
            val hours = (end - schedule.startMs).toDouble() / HOUR_MS
            val batteryPerDay = battery?.let { it.appMah / it.capacityMah * 100 * 24 / hours }
            val plugged = attempts.count { it.bool("plugged") }
            val onTimeShare = if (slots == 0L) 0.0 else onTime.toDouble() / slots

            val reasons = buildList {
                if (hours < RUN_HOURS) add("shorter than $RUN_HOURS hours")
                if (stop == null && endMs == null) add("no stop record: the run end is the last record")
                if (onTimeShare < PROCEED_ON_TIME) add("on time below 95 %")
                if (longestGap > PROCEED_GAP_MS) add("longest gap above 10 minutes")
                when {
                    batteryPerDay == null -> add("battery use not measured")
                    batteryPerDay > PROCEED_BATTERY_PERCENT_PER_DAY -> add("battery use above 3 % a day")
                }
                if (boots.isEmpty()) add("no reboot in the run")
                if (!resumed && boots.isNotEmpty()) add("fetching did not resume after a reboot")
                if (plugged > 0) add("$plugged attempts while plugged in: Doze and battery figures are not valid")
                if (failures.isNotEmpty()) add("strategy failures logged: ${failures.keys.sorted()}")
            }

            return Summary(
                strategy = Strategy.valueOf(start.string("strategy")),
                startMs = schedule.startMs,
                endMs = end,
                stopped = stop != null,
                pluggedCutoff = trailingPlugged.isNotEmpty(),
                slots = slots,
                onTimeSlots = onTime,
                missingSlots = missing,
                duplicateAttempts = attempts.size - firstAttempts.size,
                successes = successTimes.size,
                resultKinds = results.groupingBy { it.string("kind") }.eachCount(),
                failureKinds = failures,
                longestGapMs = longestGap,
                reboots = boots.size,
                rebootsResumed = resumed,
                longestRebootRecoveryMs = recoveries.filterNotNull().maxOrNull(),
                attempts = attempts.size,
                idleAttempts = attempts.count { it.bool("idle") },
                lightIdleAttempts = attempts.count { it.bool("lightIdle") },
                interactiveAttempts = attempts.count { it.bool("interactive") },
                pluggedAttempts = plugged,
                batteryLevels = if (levels.isEmpty()) null else levels.first() to levels.last(),
                batteryPercentPerDay = batteryPerDay,
                meetsProceed = reasons.isEmpty(),
                underStopGap = longestGap < STOP_GAP_MS,
                reasons = reasons,
            )
        }
    }
}

private val JsonObject.event: String get() = string("event")

private fun JsonObject.string(key: String): String = getValue(key).jsonPrimitive.content

private fun JsonObject.long(key: String): Long = getValue(key).jsonPrimitive.long

private fun JsonObject.bool(key: String): Boolean = getValue(key).jsonPrimitive.boolean

private fun minutes(ms: Long): String = "%.1f min".format(ms / MINUTE_MS.toDouble())
