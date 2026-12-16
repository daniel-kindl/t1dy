package org.t1dy.prototype.share

import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RunPlanTest {
    private val start = Instant.parse("2026-01-05T00:00:00Z")

    @Test
    fun `polls every 5 minutes except in the pause`() {
        val plan = RunPlan.create(start, 72, 58)
        assertEquals(72 * 12 - 36, plan.pollTimes().size)
        assertEquals(start, plan.pollTimes().first())
        assertEquals(plan.pauseEnd, plan.pollTimes().first { it > plan.pauseStart })
    }

    @Test
    fun `the gap request covers the pause`() {
        val plan = RunPlan.create(start, 72, 58)
        assertEquals(190, plan.gapMinutes(plan.pauseEnd))
    }

    @Test
    fun `the pause must end 1 to 20 hours before the end`() {
        RunPlan.create(start, 72, 49)
        RunPlan.create(start, 72, 68)
        assertFailsWith<IllegalArgumentException> { RunPlan.create(start, 72, 48) }
        assertFailsWith<IllegalArgumentException> { RunPlan.create(start, 72, 69) }
        assertFailsWith<IllegalArgumentException> { RunPlan.create(start, 71, 58) }
        assertFailsWith<IllegalArgumentException> {
            RunPlan(start, start.plus(Duration.ofHours(72)), start.plus(Duration.ofHours(58)), start.plus(Duration.ofHours(60)))
        }
    }
}
