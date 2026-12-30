package org.t1dy.core

import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** Protected acceptance test: which state the main screen shows (AC-030, AC-038). */
class ScreenAcceptanceTest {
    private val answered = LastResult.Answered(timeMissing = false)

    private fun screen(
        observations: List<Observation>,
        lastResult: LastResult? = answered,
        online: Boolean = true,
        now: ClockReading = clockAt(NOW),
        clock: ClockEvidence = ClockEvidence(clockAt(NOW), futureSample = false),
    ) = ScreenRules.screen(ScreenInputs(now, clock, observations, lastResult, online))

    private fun cause(screen: Screen) = assertIs<Screen.NoReading>(screen).cause

    @Test
    fun `the newest reading is current with its age`() {
        val newest = observation(minutes(2), 120)
        val screen = assertIs<Screen.Current>(screen(listOf(newest, observation(minutes(7), 130))))
        assertEquals(newest, screen.reading)
        assertEquals(minutes(2), screen.age)
        assertEquals(false, screen.offline)
        assertEquals(listOf(130, 120), screen.history.map { it.glucose.value })
    }

    @Test
    fun `a reading of 10 minutes is current and one second later no reading is current`() {
        assertIs<Screen.Current>(screen(listOf(observation(minutes(10)))))
        val old = observation(minutes(10) + seconds(1))
        val screen = assertIs<Screen.NoReading>(screen(listOf(old)))
        assertEquals(old, screen.last)
        assertEquals(minutes(10) + seconds(1), screen.age)
    }

    @Test
    fun `a sample 1 second or 5 minutes ahead is current with age 0`() {
        for (ahead in listOf(seconds(1), minutes(5))) {
            assertEquals(Duration.ZERO, assertIs<Screen.Current>(screen(listOf(observation(-ahead)))).age)
        }
    }

    @Test
    fun `a current reading stays when the phone is offline, with a note`() {
        val screen = screen(listOf(observation(minutes(7))), LastResult.Failed(SourceFailure.OFFLINE), online = false)
        assertEquals(true, assertIs<Screen.Current>(screen).offline)
    }

    @Test
    fun `each known cause is a distinct state and an unknown cause stays unknown`() {
        val old = listOf(observation(minutes(14)))
        val expected =
            mapOf(
                SourceFailure.OFFLINE to NoReadingCause.OFFLINE,
                SourceFailure.LOGIN_FAILED to NoReadingCause.LOGIN_FAILED,
                SourceFailure.BUSY to NoReadingCause.BUSY,
                SourceFailure.SOURCE_PROBLEM to NoReadingCause.SOURCE_PROBLEM,
                SourceFailure.UNKNOWN to NoReadingCause.UNKNOWN,
            )
        assertEquals(expected, SourceFailure.entries.associateWith { cause(screen(old, LastResult.Failed(it))) })
        assertEquals(NoReadingCause.UNKNOWN, cause(screen(old, answered)))
        assertEquals(NoReadingCause.OFFLINE, cause(screen(old, answered, online = false)))
    }

    @Test
    fun `an answer without any reading ever says so and names no cause`() {
        assertEquals(Screen.NeverHadReading(NOW), screen(emptyList()))
    }

    @Test
    fun `a sample without a time is no reading`() {
        val screen = assertIs<Screen.NoReading>(screen(emptyList(), LastResult.Answered(timeMissing = true)))
        assertEquals(NoReadingCause.UNKNOWN, screen.cause)
        assertNull(screen.last)
    }

    @Test
    fun `a sample from the future means that no reading is current, also offline`() {
        val clock = ClockEvidence(clockAt(NOW), futureSample = true)
        val readings = listOf(observation(minutes(1)))
        assertEquals(NoReadingCause.CLOCK_WRONG, cause(screen(readings, clock = clock)))
        val offline = screen(readings, LastResult.Failed(SourceFailure.OFFLINE), online = false, clock = clock)
        assertEquals(NoReadingCause.CLOCK_WRONG, cause(offline))
    }

    @Test
    fun `an old reading never becomes current again when the clock is set back`() {
        val old = observation(minutes(2))
        val setBack = clockAt(NOW + minutes(1), Duration.ofHours(5) + minutes(30))
        val screen = assertIs<Screen.NoReading>(screen(listOf(old), now = setBack))
        assertEquals(NoReadingCause.CLOCK_WRONG, screen.cause)
        assertEquals(old, screen.last)
        assertEquals(minutes(32), screen.age)
    }

    @Test
    fun `the age is unknown when the clock went back over a restart`() {
        val setBack = clockAt(NOW - minutes(30), seconds(40), bootCount = 2)
        val screen = assertIs<Screen.NoReading>(screen(listOf(observation(minutes(2))), now = setBack))
        assertEquals(NoReadingCause.CLOCK_WRONG, screen.cause)
        assertNull(screen.age)
    }

    @Test
    fun `the first try shows loading, but a stored current reading at once`() {
        assertIs<Screen.Loading>(screen(emptyList(), lastResult = null))
        assertIs<Screen.Loading>(screen(listOf(observation(minutes(14))), lastResult = null))
        assertIs<Screen.Current>(screen(listOf(observation(minutes(4))), lastResult = null))
    }

    @Test
    fun `the chart has the last 3 hours, oldest first`() {
        val readings = listOf(1L, 60L, 180L, 181L).map { observation(minutes(it)) }
        assertEquals(listOf(180L, 60L, 1L).map { NOW - minutes(it) }, screen(readings).history.map { it.sampleTime })
    }
}
