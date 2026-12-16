package org.t1dy.prototype.share

import java.time.Duration
import java.time.Instant

/**
 * The run of the P1 criteria (docs/evidence/prototypes/README.md): polls
 * every 5 minutes from [runStart] to [runEnd], none in the 3-hour pause,
 * which ends at least 1 hour and at most 20 hours before the run ends.
 */
data class RunPlan(val runStart: Instant, val runEnd: Instant, val pauseStart: Instant, val pauseEnd: Instant) {
    init {
        require(Duration.between(runStart, runEnd) >= MIN_RUN) { "the run must last at least 72 hours" }
        require(Duration.between(pauseStart, pauseEnd) == PAUSE) { "the pause must last 3 hours" }
        require(pauseStart >= runStart) { "the pause must start inside the run" }
        val tail = Duration.between(pauseEnd, runEnd)
        require(tail >= MIN_TAIL && tail <= MAX_TAIL) { "the pause must end 1 to 20 hours before the run ends" }
    }

    fun inPause(time: Instant): Boolean = time >= pauseStart && time < pauseEnd

    /** The poll times: one every 5 minutes from the run start, skipping the pause. */
    fun pollTimes(): List<Instant> =
        generateSequence(runStart) { it.plus(POLL_INTERVAL) }
            .takeWhile { it < runEnd }
            .filterNot { inPause(it) }
            .toList()

    /** The gap request covers the pause plus [GAP_MARGIN] at each side. */
    fun gapMinutes(now: Instant): Int =
        (Duration.between(pauseStart, now).plus(GAP_MARGIN).toMinutes().toInt()).coerceAtMost(ShareClient.MAX_MINUTES)

    companion object {
        val POLL_INTERVAL: Duration = Duration.ofMinutes(5)
        val PAUSE: Duration = Duration.ofHours(3)
        val MIN_RUN: Duration = Duration.ofHours(72)
        val MIN_TAIL: Duration = Duration.ofHours(1)
        val MAX_TAIL: Duration = Duration.ofHours(20)
        val GAP_MARGIN: Duration = Duration.ofMinutes(10)

        /** The latest-reading poll asks for the last hour, at most 12 readings. */
        const val POLL_MINUTES = 60
        const val POLL_MAX_COUNT = 12

        fun create(start: Instant, hours: Long, pauseAfterHours: Long): RunPlan {
            val pauseStart = start.plus(Duration.ofHours(pauseAfterHours))
            return RunPlan(start, start.plus(Duration.ofHours(hours)), pauseStart, pauseStart.plus(PAUSE))
        }
    }
}
