package org.t1dy.core

import java.time.Duration
import java.time.Instant

/** Why no reading is current. */
public enum class NoReadingCause {
    OFFLINE,
    LOGIN_FAILED,
    BUSY,
    SOURCE_PROBLEM,
    CLOCK_WRONG,
    UNKNOWN,
}

/** The state of the main screen. Only [Current] may show a value as the present one. */
public sealed interface Screen {
    /** The time that this state is true for: the right end of the chart. */
    public val asOf: Instant

    /** The readings of the chart, oldest first. */
    public val history: List<Observation>

    /** No answer yet and nothing stored that is current. */
    public data class Loading(
        override val asOf: Instant,
        override val history: List<Observation>,
    ) : Screen

    public data class Current(
        val reading: Observation,
        val age: Duration,
        val offline: Boolean,
        override val asOf: Instant,
        override val history: List<Observation>,
    ) : Screen

    /** [last] is the newest accepted reading. [age] is null when the phone cannot know it. */
    public data class NoReading(
        val cause: NoReadingCause,
        val last: Observation?,
        val age: Duration?,
        override val asOf: Instant,
        override val history: List<Observation>,
    ) : Screen

    /** The source answers, but has never had a reading. */
    public data class NeverHadReading(
        override val asOf: Instant,
    ) : Screen {
        override val history: List<Observation> get() = emptyList()
    }
}

/** All that decides the main screen. The same inputs always give the same [Screen] (AC-042). */
public data class ScreenInputs(
    val now: ClockReading,
    val clock: ClockEvidence,
    val observations: List<Observation>,
    val lastResult: LastResult?,
    val online: Boolean,
)

/** The end of the last try to reach the source. */
public sealed interface LastResult {
    /** [timeMissing]: at least one sample had no time. */
    public data class Answered(
        val timeMissing: Boolean,
    ) : LastResult

    public data class Failed(
        val failure: SourceFailure,
    ) : LastResult
}

public object ScreenRules {
    /** The time range of the chart. */
    public val HISTORY: Duration = Duration.ofHours(3)

    public fun screen(inputs: ScreenInputs): Screen {
        val (now, clock, observations, lastResult, online) = inputs
        val asOf = ClockCheck.latestPossible(clock.reference, now)
        val clockWrong = clock.futureSample || ClockCheck.wentBack(clock.reference, now)
        val shown = (asOf - HISTORY)..(asOf + Freshness.FUTURE_LIMIT)
        val history = observations.filter { it.sampleTime in shown }.sortedBy { it.sampleTime }
        val newest = observations.maxByOrNull { it.sampleTime }

        fun noReading(
            cause: NoReadingCause,
            ageKnown: Boolean = true,
        ) = Screen.NoReading(
            cause = cause,
            last = newest,
            age = newest?.takeIf { ageKnown }?.let { Freshness.age(it.sampleTime, asOf) },
            asOf = asOf,
            history = history,
        )

        return when {
            clockWrong -> {
                noReading(NoReadingCause.CLOCK_WRONG, ageKnown = isTimeKnown(clock, now))
            }

            newest != null && isTimeKnown(clock, now) && Freshness.isCurrent(newest.sampleTime, asOf) -> {
                Screen.Current(newest, Freshness.age(newest.sampleTime, asOf), !online, asOf, history)
            }

            !online -> {
                noReading(NoReadingCause.OFFLINE)
            }

            lastResult == null -> {
                Screen.Loading(asOf, history)
            }

            lastResult is LastResult.Failed -> {
                noReading(lastResult.failure.toCause())
            }

            newest == null && !(lastResult as LastResult.Answered).timeMissing -> {
                Screen.NeverHadReading(asOf)
            }

            else -> {
                noReading(NoReadingCause.UNKNOWN)
            }
        }
    }

    /**
     * Only in the same boot does T1Dy know how much time passed since the clock was in order.
     * After a restart, a stored reading is not current until the source confirms the time.
     */
    private fun isTimeKnown(
        clock: ClockEvidence,
        now: ClockReading,
    ) = !clock.futureSample && clock.reference?.bootCount == now.bootCount

    private fun SourceFailure.toCause() =
        when (this) {
            SourceFailure.OFFLINE -> NoReadingCause.OFFLINE
            SourceFailure.LOGIN_FAILED -> NoReadingCause.LOGIN_FAILED
            SourceFailure.BUSY -> NoReadingCause.BUSY
            SourceFailure.SOURCE_PROBLEM -> NoReadingCause.SOURCE_PROBLEM
            SourceFailure.UNKNOWN -> NoReadingCause.UNKNOWN
        }
}
