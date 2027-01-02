package org.t1dy.core

import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Protected acceptance test: the time rules of Q1 and Q6 behind AC-030 and AC-038. */
class FreshnessAcceptanceTest {
    @Test
    fun `a reading is current up to 10 minutes and old after that`() {
        assertTrue(Freshness.isCurrent(NOW, NOW))
        assertTrue(Freshness.isCurrent(NOW - minutes(10), NOW))
        assertFalse(Freshness.isCurrent(NOW - minutes(10) - Duration.ofMillis(1), NOW))
    }

    @Test
    fun `a sample up to 5 minutes ahead is current with age 0`() {
        for (ahead in listOf(seconds(1), minutes(5))) {
            assertTrue(Freshness.isCurrent(NOW + ahead, NOW))
            assertEquals(Duration.ZERO, Freshness.age(NOW + ahead, NOW))
        }
    }

    @Test
    fun `a sample more than 5 minutes ahead is never current`() {
        assertFalse(Freshness.isCurrent(NOW + minutes(5) + seconds(1), NOW))
    }

    @Test
    fun `the age is the time since the sample`() {
        assertEquals(seconds(150), Freshness.age(NOW - seconds(150), NOW))
    }

    @Test
    fun `a sample without a time or more than 5 minutes ahead is quarantined`() {
        val missing = SourceSample(null, mg(100), Trend.FLAT)
        val edge = sample(-minutes(5))
        val ahead = sample(-minutes(5) - seconds(1))
        val intake = Intake.of(SOURCE, listOf(sample(minutes(2)), missing, edge, ahead), NOW)

        assertEquals(listOf(NOW - minutes(2), NOW + minutes(5)), intake.accepted.map { it.sampleTime }.sorted())
        assertEquals(
            setOf(
                QuarantinedSample(SOURCE, missing, QuarantineReason.TIME_MISSING),
                QuarantinedSample(SOURCE, ahead, QuarantineReason.TIME_IN_FUTURE),
            ),
            intake.quarantined.toSet(),
        )
    }

    @Test
    fun `a clock that was set back is detected in the same boot`() {
        val reference = clockAt(NOW)
        val later = Duration.ofHours(5) + minutes(30)
        assertFalse(ClockCheck.wentBack(reference, clockAt(NOW + minutes(30), later)))
        assertTrue(ClockCheck.wentBack(reference, clockAt(NOW + minutes(2), later)))
        assertEquals(NOW + minutes(30), ClockCheck.latestPossible(reference, clockAt(NOW + minutes(2), later)))
    }

    @Test
    fun `a clock that was set back is detected after a restart of the phone`() {
        val reference = clockAt(NOW)
        assertTrue(ClockCheck.wentBack(reference, clockAt(NOW - minutes(2), seconds(40), bootCount = 2)))
        assertFalse(ClockCheck.wentBack(reference, clockAt(NOW + minutes(2), seconds(40), bootCount = 2)))
    }

    @Test
    fun `a small correction of the clock is normal but never makes a reading younger`() {
        val reference = clockAt(NOW)
        val corrected = clockAt(NOW + minutes(9), Duration.ofHours(5) + minutes(9) + seconds(40))
        assertFalse(ClockCheck.wentBack(reference, corrected))
        assertEquals(NOW + minutes(9) + seconds(40), ClockCheck.latestPossible(reference, corrected))
    }
}
