package org.t1dy.core

import java.time.Instant

/** The trend that the source reported. T1Dy never computes one (Q5). */
public enum class Trend {
    DOUBLE_UP,
    SINGLE_UP,
    FORTY_FIVE_UP,
    FLAT,
    FORTY_FIVE_DOWN,
    SINGLE_DOWN,
    DOUBLE_DOWN,
    UNKNOWN,
}

/** Where a reading came from. Identity of a reading is its source and its sample time (Q6). */
@JvmInline
public value class SourceId(
    public val value: String,
)

/** A reading as a source delivered it, before the time check. */
public data class SourceSample(
    val sampleTime: Instant?,
    val glucose: MilligramsPerDeciliter,
    val trend: Trend,
)

/** An accepted reading. It never changes after it is stored. */
public data class Observation(
    val source: SourceId,
    val sampleTime: Instant,
    val glucose: MilligramsPerDeciliter,
    val trend: Trend,
)

public enum class QuarantineReason { TIME_MISSING, TIME_IN_FUTURE }

/** A sample with an uncertain time: stored, but never shown and never used (Q6). */
public data class QuarantinedSample(
    val source: SourceId,
    val sample: SourceSample,
    val reason: QuarantineReason,
)

public data class Intake(
    val accepted: List<Observation>,
    val quarantined: List<QuarantinedSample>,
) {
    public companion object {
        /** Sorts samples by the time rule of Q6: at most 5 minutes ahead of [now] is accepted. */
        public fun of(
            source: SourceId,
            samples: List<SourceSample>,
            now: Instant,
        ): Intake {
            val accepted = mutableListOf<Observation>()
            val quarantined = mutableListOf<QuarantinedSample>()
            for (sample in samples) {
                val time = sample.sampleTime
                when {
                    time == null -> {
                        quarantined += QuarantinedSample(source, sample, QuarantineReason.TIME_MISSING)
                    }

                    Freshness.isTooFarAhead(time, now) -> {
                        quarantined += QuarantinedSample(source, sample, QuarantineReason.TIME_IN_FUTURE)
                    }

                    else -> {
                        accepted += Observation(source, time, sample.glucose, sample.trend)
                    }
                }
            }
            return Intake(accepted, quarantined)
        }
    }
}
