package org.t1dy.core

import java.time.Duration
import java.time.Instant

public object Freshness {
    /** A reading older than this is never shown as current (Q1). */
    public val CURRENT_LIMIT: Duration = Duration.ofMinutes(10)

    /** A sample further ahead of the phone clock than this is quarantined (Q6). */
    public val FUTURE_LIMIT: Duration = Duration.ofMinutes(5)

    /** The age of a sample. A sample that is slightly ahead has the age 0. */
    public fun age(sampleTime: Instant, now: Instant): Duration = TODO()

    public fun isCurrent(sampleTime: Instant, now: Instant): Boolean = TODO()
}
