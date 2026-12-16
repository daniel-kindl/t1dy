package org.t1dy.prototype.background

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject

class SummaryTest {
    private val minute = 60_000L
    private val start = 1_800_000_000_000L
    private val schedule = Schedule(start, 5 * minute)

    private fun state(idle: Boolean = true, plugged: Boolean = false, battery: Int = 80) =
        DeviceState(0, idle, idle, false, battery, plugged, 7, true)

    /** One attempt and one result for [slot], [lateMs] after its planned time. */
    private fun fetch(slot: Long, lateMs: Long = 10_000, ok: Boolean = true, plugged: Boolean = false): List<JsonObject> {
        val time = schedule.plannedAt(slot) + lateMs
        return listOf(
            Records.attempt(slot, schedule.plannedAt(slot), time, state(plugged = plugged)),
            Records.result(slot, time + 1_000, ok, if (ok) "ok" else "network", 1_000),
        )
    }

    private fun run(vararg parts: List<JsonObject>, end: Long = start + 60 * minute): List<JsonObject> =
        listOf(Records.start(start - 5_000, Strategy.ALARM_CLOCK, schedule, "http")) +
            parts.flatMap { it } + Records.stop(end)

    @Test
    fun `counts on-time slots, late slots and missing slots`() {
        val records = run(
            *(0L..11L).filter { it != 3L && it != 7L }.map { fetch(it) }.toTypedArray(),
            fetch(3, lateMs = 3 * minute),
        )
        val summary = Summary.of(records)
        assertEquals(Strategy.ALARM_CLOCK, summary.strategy)
        assertEquals(12, summary.slots)
        assertEquals(10, summary.onTimeSlots)
        assertEquals(1, summary.missingSlots)
    }

    @Test
    fun `the longest gap includes the run start, failures and the run end`() {
        val records = run(
            *(0L..11L).filter { it != 5L && it != 7L }.map { fetch(it) }.toTypedArray(),
            fetch(5, ok = false),
        )
        // Successes at 30 and 40 minutes (+11 s): slot 5 failed and slot 7 is missing.
        assertEquals(10 * minute, Summary.of(records).longestGapMs)

        val silent = run(fetch(0, ok = false))
        assertEquals(60 * minute, Summary.of(silent).longestGapMs)

        val endsEarly = run(fetch(0), end = start + 30 * minute)
        assertEquals(30 * minute - 11_000, Summary.of(endsEarly).longestGapMs)
    }

    @Test
    fun `an attempt more than 2 minutes late is not on time`() {
        val records = run(fetch(0, lateMs = 2 * minute), fetch(1, lateMs = 2 * minute + 1))
        assertEquals(1, Summary.of(records).onTimeSlots)
    }

    @Test
    fun `a second attempt for the same slot is counted once`() {
        val records = run(fetch(0, lateMs = 3 * minute), fetch(0))
        val summary = Summary.of(records)
        assertEquals(0, summary.onTimeSlots)
        assertEquals(1, summary.duplicateAttempts)
    }

    @Test
    fun `fetching resumed after a reboot without a new start`() {
        val boot = listOf(Records.boot(start + 21 * minute, 30_000, 8))
        val resumed = Summary.of(run(fetch(0), fetch(1), boot, fetch(5)))
        assertEquals(1, resumed.reboots)
        assertTrue(resumed.rebootsResumed)
        assertEquals(4 * minute + 11_000, resumed.longestRebootRecoveryMs)

        val stuck = Summary.of(run(fetch(0), boot))
        assertFalse(stuck.rebootsResumed)

        assertFalse(Summary.of(run(fetch(0))).rebootsResumed, "a run without a reboot has not shown a resume")
    }

    @Test
    fun `each reboot needs its own fetch before the next reboot`() {
        val first = listOf(Records.boot(start + 11 * minute, 30_000, 8))
        val second = listOf(Records.boot(start + 21 * minute, 30_000, 9))
        val summary = Summary.of(run(fetch(0), first, second, fetch(5)))
        assertEquals(2, summary.reboots)
        assertFalse(summary.rebootsResumed)
    }

    @Test
    fun `attempts after the phone is plugged in at the end are cut off`() {
        val records = run(fetch(0), fetch(1), fetch(2, plugged = true), fetch(3, plugged = true), end = start + 20 * minute + 30_000)
        val summary = Summary.of(records)
        assertEquals(start + 10 * minute + 10_000, summary.endMs)
        assertTrue(summary.pluggedCutoff)
        assertEquals(3, summary.slots)
        assertEquals(1, summary.missingSlots, "the slot of the plugged attempt is not measured as on time")
        assertEquals(0, summary.pluggedAttempts)
        assertFalse(summary.reasons.any { "plugged" in it }, summary.reasons.toString())
    }

    @Test
    fun `a wake deferred until the plug-in leaves its slots missing`() {
        // Slot 2 should have run at 10 minutes; the phone only woke it at the plug-in, 3 hours later.
        val records = run(fetch(0), fetch(1), fetch(2, lateMs = 3 * 60 * minute, plugged = true), end = start + 4 * 60 * minute)
        val summary = Summary.of(records)
        assertEquals(start + 3 * 60 * minute + 10 * minute, summary.endMs)
        assertEquals(38, summary.slots)
        assertEquals(36, summary.missingSlots)
        assertTrue(summary.longestGapMs > 3 * 60 * minute)
    }

    @Test
    fun `a strategy failure keeps the run from meeting the thresholds`() {
        val records = run(fetch(0), listOf(Records.failure(start + minute, "fgs_start_ForegroundServiceStartNotAllowedException")))
        val summary = Summary.of(records)
        assertEquals(mapOf("fgs_start_ForegroundServiceStartNotAllowedException" to 1), summary.failureKinds)
        assertTrue(summary.reasons.any { "strategy failures" in it })
    }

    @Test
    fun `only records after the last start count`() {
        val old = listOf(Records.start(1, Strategy.WORK_MANAGER, Schedule(1, minute), "local")) + fetch(0) + Records.stop(2)
        val summary = Summary.of(old + run(fetch(0)))
        assertEquals(Strategy.ALARM_CLOCK, summary.strategy)
        assertEquals(1, summary.onTimeSlots)
    }

    @Test
    fun `reports idle and plugged attempts`() {
        val summary = Summary.of(run(fetch(0), fetch(1, plugged = true), fetch(2)))
        assertEquals(3, summary.idleAttempts)
        assertEquals(1, summary.pluggedAttempts)
        assertTrue(summary.reasons.any { "plugged" in it })
    }

    @Test
    fun `battery use is scaled to 24 hours of the run`() {
        val dump = """
            |  Estimated power use (mAh):
            |    Capacity: 5000, Rated: 4900, Typical: 5000, Computed drain: 0, actual drain: 0
            |  UID u0a217: 23.9 fgs: 12.8 cached: 0.0153
            |      cpu=12.7
            |  UID u0a2170: 99
        """.trimMargin()
        val use = BatteryUse.parse(dump, "u0a217")
        assertEquals(BatteryUse(5000.0, 23.9), use)
        // 23.9 mAh of 5000 over 12 hours is 0.956 % a day.
        val summary = Summary.of(run(fetch(0), end = start + 12 * 60 * minute), use)
        assertEquals(0.956, summary.batteryPercentPerDay!!, 0.0001)
        assertNull(Summary.of(run(fetch(0))).batteryPercentPerDay)
        assertNull(BatteryUse.parse(dump, "u0a999"))
    }

    @Test
    fun `meets the proceed thresholds only with every condition`() {
        val hours = 72L
        val end = start + hours * 60 * minute
        val slots = schedule.slotsUntil(end)
        val boot = listOf(Records.boot(schedule.plannedAt(100) + 30_000, 30_000, 8))
        val all = (0 until slots).map { fetch(it) }
        val good = BatteryUse(5000.0, 400.0)
        val records = run(*all.take(101).toTypedArray(), boot, *all.drop(101).toTypedArray(), end = end)
        val summary = Summary.of(records, good)
        assertTrue(summary.meetsProceed, summary.reasons.toString())
        assertTrue(summary.underStopGap)

        assertFalse(Summary.of(records, BatteryUse(5000.0, 500.0)).meetsProceed, "3.33 % a day")
        assertFalse(Summary.of(records).meetsProceed, "battery not measured")
        val short = run(*all.take(101).toTypedArray(), boot, *all.drop(101).take(10).toTypedArray(), end = schedule.plannedAt(111))
        assertFalse(Summary.of(short, good).meetsProceed, "shorter than 72 hours")
    }
}
