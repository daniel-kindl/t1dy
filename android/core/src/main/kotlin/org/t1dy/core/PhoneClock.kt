package org.t1dy.core

import java.time.Duration
import java.time.Instant

/**
 * One look at the clocks of the phone. [sinceBoot] never jumps, but restarts at each boot,
 * so [bootCount] says which boot it belongs to.
 */
public data class ClockReading(
    val wall: Instant,
    val sinceBoot: Duration,
    val bootCount: Int,
)

/** The clocks of the phone. */
public fun interface PhoneClock {
    public fun read(): ClockReading
}

/**
 * What T1Dy knows about the phone clock. [reference] is the last look that was in order.
 * [futureSample] is true from an answer that shows a slow phone clock, by a sample that is too far
 * ahead or by the time of the server, until an answer that does not.
 */
public data class ClockEvidence(
    val reference: ClockReading?,
    val futureSample: Boolean,
) {
    public companion object {
        public val NONE: ClockEvidence = ClockEvidence(reference = null, futureSample = false)
    }
}

/** Detects a clock that was set back, which would make an old reading look current (Q6). */
public object ClockCheck {
    /** Small corrections by the network time are normal. */
    public val TOLERANCE: Duration = Duration.ofMinutes(1)

    /** The time now, never earlier than [reference] and the time since then allow. */
    public fun latestPossible(
        reference: ClockReading?,
        now: ClockReading,
    ): Instant {
        if (reference == null) return now.wall
        val sameBoot = reference.bootCount == now.bootCount
        val passed = if (sameBoot) now.sinceBoot - reference.sinceBoot else Duration.ZERO
        return maxOf(now.wall, reference.wall + passed)
    }

    public fun wentBack(
        reference: ClockReading?,
        now: ClockReading,
    ): Boolean = Duration.between(now.wall, latestPossible(reference, now)) > TOLERANCE
}
