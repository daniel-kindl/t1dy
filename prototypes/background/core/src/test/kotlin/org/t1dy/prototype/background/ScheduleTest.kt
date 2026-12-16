package org.t1dy.prototype.background

import kotlin.test.Test
import kotlin.test.assertEquals

class ScheduleTest {
    private val schedule = Schedule(startMs = 1_000_000, intervalMs = 300_000)

    @Test
    fun `slot n is planned at start plus n intervals`() {
        assertEquals(1_000_000, schedule.plannedAt(0))
        assertEquals(1_900_000, schedule.plannedAt(3))
    }

    @Test
    fun `the next slot follows the last one when it is still ahead`() {
        assertEquals(4, schedule.nextSlot(afterSlot = 3, nowMs = schedule.plannedAt(3) + 10_000))
    }

    @Test
    fun `a late wake skips the slots that are already past`() {
        assertEquals(8, schedule.nextSlot(afterSlot = 3, nowMs = schedule.plannedAt(7) + 1))
        assertEquals(8, schedule.nextSlot(afterSlot = 3, nowMs = schedule.plannedAt(7)))
    }

    @Test
    fun `before the start the first slot is slot 0`() {
        assertEquals(0, schedule.nextSlot(afterSlot = -1, nowMs = 0))
    }

    @Test
    fun `slots are counted in a half-open range`() {
        assertEquals(0, schedule.slotsUntil(1_000_000))
        assertEquals(1, schedule.slotsUntil(1_000_001))
        assertEquals(12, schedule.slotsUntil(1_000_000 + 3_600_000))
    }
}
