package org.t1dy.prototype.share

import java.time.Duration
import java.time.Instant
import kotlin.math.ceil
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.long

enum class Verdict { PROCEED, REVISE, STOP }

/** Count, median, 95th percentile and maximum, by the nearest-rank method. */
data class DelayStats(val count: Int, val median: Duration?, val p95: Duration?, val max: Duration?) {
    companion object {
        fun of(delays: List<Duration>): DelayStats {
            val sorted = delays.sorted()
            fun rank(fraction: Double): Duration? =
                if (sorted.isEmpty()) null else sorted[ceil(fraction * sorted.size).toInt().coerceIn(1, sorted.size) - 1]
            return DelayStats(sorted.size, rank(0.5), rank(0.95), sorted.lastOrNull())
        }
    }
}

/** The aggregate figures of the P1 record. It holds times and counts, never a glucose value. */
data class Summary(
    val readsWorked: Boolean,
    val complete: Boolean,
    val liveSamples: Int,
    val delays: DelayStats,
    val notSeenByPoll: Int,
    val withinStaleShare: Double,
    val referenceOk: Boolean,
    val gapOk: Boolean,
    val gapHasAllReference: Boolean,
    val pauseSlotsFilled: Int,
    val emptyPauseSlots: List<Instant>,
    val unexplainedGaps: List<Instant>,
    val sessionStarts: Int,
    val restarts: Int,
    val renewals: Int,
    val manualRenewals: Int,
    val errors: Map<String, Int>,
    val verdict: Verdict,
    val reasons: List<String>,
) {
    fun render(): String = buildString {
        appendLine("verdict: $verdict")
        reasons.forEach { appendLine("  - $it") }
        appendLine("reads worked: $readsWorked; run complete: $complete")
        appendLine("live-window reference samples: $liveSamples, not seen by a poll: $notSeenByPoll")
        appendLine(
            "first-seen delay: count ${delays.count}, median ${minutes(delays.median)}, " +
                "p95 ${minutes(delays.p95)}, max ${minutes(delays.max)}",
        )
        appendLine("first seen within 10 min: ${"%.1f".format(withinStaleShare * 100)} %")
        appendLine(
            "gap: gap request ok $gapOk, reference request ok $referenceOk, " +
                "gap has every reference sample $gapHasAllReference, slots filled $pauseSlotsFilled of $PAUSE_SLOTS",
        )
        appendLine("empty pause slots: ${emptyPauseSlots.joinToString().ifEmpty { "none" }}")
        appendLine("unexplained gaps (5-min slots): ${unexplainedGaps.size}")
        unexplainedGaps.forEach { appendLine("  - $it") }
        appendLine("sessions: starts $sessionStarts, restarts $restarts, renewals $renewals, manual renewals $manualRenewals")
        appendLine("errors: ${errors.entries.joinToString { "${it.key} ${it.value}" }.ifEmpty { "none" }}")
    }

    companion object {
        const val PAUSE_SLOTS = 36
        const val MIN_FILLED_SLOTS = 34
        const val MIN_WITHIN_STALE = 0.95
        val STALE: Duration = Duration.ofMinutes(10)

        private fun minutes(duration: Duration?): String =
            duration?.let { "%.1f min".format(it.toMillis() / MILLIS_PER_MINUTE) } ?: "n/a"

        private const val MILLIS_PER_MINUTE = 60_000.0

        fun of(events: List<JsonObject>): Summary {
            val plan = events.firstOrNull { it.type == "run" }?.let(Probe::planOf)
                ?: error("the log has no run event")
            val reads = events.filter { it.type == "request" && it.string("request") != "login" }
            val okReads = reads.filter { it.ok }
            fun samplesOf(request: String) = okReads.filter { it.string("request") == request }.flatMap { it.samples }.toSet()

            val referenceSet = okReads.flatMap { it.samples }.toSet()
            val live = referenceSet.filter { it >= plan.runStart && it < plan.runEnd && !plan.inPause(it) }
            val firstSeen = HashMap<Instant, Instant>()
            okReads.filter { it.string("request") == "poll" }.forEach { poll ->
                val at = poll.instant("at")
                poll.samples.forEach { sample -> firstSeen.merge(sample, at) { old, new -> minOf(old, new) } }
            }
            val delays = live.mapNotNull { sample -> firstSeen[sample]?.let { Duration.between(sample, it) } }
            val within = delays.count { it <= STALE }
            val withinShare = if (live.isEmpty()) 0.0 else within.toDouble() / live.size

            val gap = samplesOf("gap").filter(plan::inPause).toSet()
            val references = okReads.filter { it.string("request") == "reference" && coversPause(it, plan) }
            val reference = references.flatMap { it.samples }.filter(plan::inPause).toSet()
            val referenceOk = references.isNotEmpty()
            val gapOk = okReads.any { it.string("request") == "gap" }
            val pauseSlots = slots(plan.pauseStart, plan.pauseEnd)
            val emptyPause = pauseSlots.filter { slot -> (gap + reference).none { inSlot(it, slot) } }
            val unexplained = slots(plan.runStart, plan.runEnd).filter { slot -> referenceSet.none { inSlot(it, slot) } }

            val sessions = events.filter { it.type == "session" }
            val renewals = sessions.filter { it.string("kind") == "renewal" }
            // The owner's confirmation is the manual action, logged even when no login followed.
            val manual = maxOf(events.count { it.type == "owner_fixed" }, renewals.count { !(it["automatic"] as JsonPrimitive).boolean })
            val errors = reads.filterNot { it.ok }.plus(events.filter { it.type == "request" && it.string("request") == "login" })
                .groupingBy { "${it.string("request")}:${it.string("failure")}" + (it.string("code")?.let { c -> ":$c" } ?: "") }
                .eachCount()
                .toSortedMap()

            val summary = Summary(
                readsWorked = okReads.isNotEmpty(),
                complete = events.any { it.type == "end" },
                liveSamples = live.size,
                delays = DelayStats.of(delays),
                notSeenByPoll = live.size - delays.size,
                withinStaleShare = withinShare,
                referenceOk = referenceOk,
                gapOk = gapOk,
                gapHasAllReference = referenceOk && gapOk && gap.containsAll(reference),
                pauseSlotsFilled = pauseSlots.size - emptyPause.size,
                emptyPauseSlots = emptyPause,
                unexplainedGaps = unexplained,
                sessionStarts = sessions.count { it.string("kind") == "start" },
                restarts = sessions.count { it.string("kind") == "restart" },
                renewals = renewals.size,
                manualRenewals = manual,
                errors = errors,
                verdict = Verdict.REVISE,
                reasons = emptyList(),
            )
            val (verdict, reasons) = judge(summary)
            return summary.copy(verdict = verdict, reasons = reasons)
        }

        /** The proceed and stop rules of the P1 record. */
        fun judge(summary: Summary): Pair<Verdict, List<String>> {
            val stop = buildList {
                if (!summary.readsWorked) add("Share could not be read")
                if (summary.manualRenewals > 0) add("a session renewal needed manual action")
            }
            if (stop.isNotEmpty()) return Verdict.STOP to stop
            val missing = buildList {
                if (!summary.complete) add("the run is not complete")
                if (summary.withinStaleShare < MIN_WITHIN_STALE) add("fewer than 95 % first seen within 10 minutes")
                if (!summary.referenceOk) add("the reference request did not succeed")
                if (!summary.gapHasAllReference) add("the gap request does not return every reference sample of the pause")
                if (summary.pauseSlotsFilled < MIN_FILLED_SLOTS) add("fewer than 34 of 36 pause slots filled")
                if (summary.renewals == 0) add("no session renewal observed: renewal untested")
            }
            return if (missing.isEmpty()) Verdict.PROCEED to listOf("all proceed rules hold") else Verdict.REVISE to missing
        }

        /**
         * A reference request counts only when its window covers the whole
         * pause and Share did not cut the answer at maxCount before it.
         */
        private fun coversPause(request: JsonObject, plan: RunPlan): Boolean {
            val at = request.instant("at")
            val minutes = (request["minutes"] as? JsonPrimitive)?.long ?: return false
            val maxCount = (request["maxCount"] as? JsonPrimitive)?.long ?: return false
            val samples = request.samples
            val windowCovers = !at.minus(Duration.ofMinutes(minutes)).isAfter(plan.pauseStart) && !at.isBefore(plan.pauseEnd)
            val notCut = samples.size < maxCount || samples.minOrNull()?.let { !it.isAfter(plan.pauseStart) } == true
            return windowCovers && notCut
        }

        private fun slots(from: Instant, to: Instant): List<Instant> =
            generateSequence(from) { it.plus(RunPlan.POLL_INTERVAL) }.takeWhile { it < to }.toList()

        private fun inSlot(sample: Instant, slot: Instant): Boolean =
            sample >= slot && sample < slot.plus(RunPlan.POLL_INTERVAL)

        private val JsonObject.ok: Boolean get() = (this["ok"] as? JsonPrimitive)?.boolean == true

        private val JsonObject.samples: List<Instant>
            get() = (this["samples"] as? JsonArray)?.map { Instant.ofEpochMilli((it as JsonPrimitive).long) }.orEmpty()
    }
}
