package org.t1dy.prototype.share

import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val T0: Instant = Instant.parse("2026-01-05T00:00:00Z")
private val PLAN = RunPlan.create(T0, 72, 58)
private fun min(n: Long): Duration = Duration.ofMinutes(n)

/**
 * A synthetic 72-hour log with known answers. Sample k has sample time
 * T0 + 5k min + 1 min and is first seen by the next poll (delay 4 min),
 * except as each test changes it. The last sample comes after the last
 * poll, so only the reference request returns it. The last sample before
 * the pause is first seen after it, 3 h 4 min late.
 */
private class SyntheticRun {
    val all = (0L until 864L).map { T0.plus(min(5 * it + 1)) }
    val missing = mutableSetOf<Instant>()
    val lateBy = mutableMapOf<Instant, Duration>()
    val neverPolled = mutableSetOf<Instant>()
    val gapLacks = mutableSetOf<Instant>()
    val sessions = mutableListOf("start" to true, "renewal" to true)
    var referenceOk = true
    var referenceAt: Instant = PLAN.runEnd
    var ownerFixed = false
    var complete = true

    fun events(): List<JsonObject> = buildList {
        add(event("run", T0) {
            put("runStart", PLAN.runStart.toEpochMilli())
            put("runEnd", PLAN.runEnd.toEpochMilli())
            put("pauseStart", PLAN.pauseStart.toEpochMilli())
            put("pauseEnd", PLAN.pauseEnd.toEpochMilli())
        })
        sessions.forEach { (kind, automatic) ->
            add(event("session", T0) {
                put("kind", kind)
                put("automatic", automatic)
            })
        }
        val present = all.filterNot { it in missing }
        val firstPoll = present.filterNot { it in neverPolled }.mapNotNull { sample ->
            PLAN.pollTimes().firstOrNull { it >= sample.plus(min(4)).plus(lateBy[sample] ?: Duration.ZERO) }?.let { sample to it }
        }.toMap()
        PLAN.pollTimes().forEach { poll ->
            add(request("poll", poll, firstPoll.filterValues { it == poll }.keys))
        }
        add(request("gap", PLAN.pauseEnd, present.filter { PLAN.inPause(it) && it !in gapLacks }))
        if (referenceOk) {
            add(request("reference", referenceAt, present.filter { it >= referenceAt.minus(Duration.ofHours(24)) && it < referenceAt }))
            add(request("reference", referenceAt, present.filter { it in neverPolled || it !in firstPoll }))
        } else {
            add(event("request", PLAN.runEnd) {
                put("request", "reference")
                put("ok", false)
                put("failure", "NETWORK")
            })
        }
        if (ownerFixed) add(event("owner_fixed", PLAN.runEnd) {})
        if (complete) add(event("end", PLAN.runEnd) {})
    }

    fun request(name: String, at: Instant, samples: Collection<Instant>, minutes: Int = 1440) = event("request", at) {
        put("request", name)
        put("ok", true)
        put("minutes", minutes)
        put("maxCount", 288)
        put("samples", JsonArray(samples.map { JsonPrimitive(it.toEpochMilli()) }))
    }

    private fun event(type: String, at: Instant, fields: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) =
        buildJsonObject {
            put("type", type)
            put("at", at.toEpochMilli())
            fields()
        }
}

class SummaryTest {
    @Test
    fun `percentiles use the nearest rank`() {
        val stats = DelayStats.of((1L..20L).map(::min).shuffled())
        assertEquals(DelayStats(20, min(10), min(19), min(20)), stats)
        assertEquals(DelayStats(0, null, null, null), DelayStats.of(emptyList()))
        assertEquals(DelayStats(1, min(3), min(3), min(3)), DelayStats.of(listOf(min(3))))
    }

    @Test
    fun `a clean run reproduces its known figures and proceeds`() {
        val run = SyntheticRun()
        val live = run.all.filterNot { PLAN.inPause(it) }
        run.lateBy += live.take(10).associateWith { min(15) }
        run.neverPolled += live.drop(100).take(2)
        val pauseSamples = run.all.filter { PLAN.inPause(it) }
        run.missing += pauseSamples.take(2)
        val summary = Summary.of(run.events())

        assertEquals(828, summary.liveSamples)
        assertEquals(DelayStats(825, min(4), min(4), min(184)), summary.delays)
        assertEquals(3, summary.notSeenByPoll)
        assertEquals(814.0 / 828, summary.withinStaleShare, 1e-9)
        assertEquals(34, summary.pauseSlotsFilled)
        assertEquals(listOf(PLAN.pauseStart, PLAN.pauseStart.plus(min(5))), summary.emptyPauseSlots)
        assertEquals(summary.emptyPauseSlots, summary.unexplainedGaps)
        assertTrue(summary.gapHasAllReference)
        assertEquals(1 to 0, summary.renewals to summary.manualRenewals)
        assertEquals(Verdict.PROCEED, summary.verdict)
    }

    @Test
    fun `three empty pause slots fail the gap gate`() {
        val run = SyntheticRun()
        run.missing += run.all.filter { PLAN.inPause(it) }.take(3)
        val summary = Summary.of(run.events())
        assertEquals(33, summary.pauseSlotsFilled)
        assertEquals(Verdict.REVISE, summary.verdict)
    }

    @Test
    fun `a gap request without every reference sample fails`() {
        val run = SyntheticRun()
        run.gapLacks += run.all.first { PLAN.inPause(it) }
        assertEquals(Verdict.REVISE to false, Summary.of(run.events()).let { it.verdict to it.gapHasAllReference })
    }

    @Test
    fun `a failed reference request cannot proceed`() {
        val run = SyntheticRun()
        run.referenceOk = false
        val summary = Summary.of(run.events())
        assertEquals(false to Verdict.REVISE, summary.referenceOk to summary.verdict)
    }

    @Test
    fun `fewer than 95 percent within 10 minutes fails`() {
        val run = SyntheticRun()
        run.lateBy += run.all.filterNot { PLAN.inPause(it) }.take(42).associateWith { min(10) }
        val summary = Summary.of(run.events())
        assertEquals(784.0 / 828, summary.withinStaleShare, 1e-9)
        assertEquals(Verdict.REVISE, summary.verdict)
        run.lateBy.clear()
        run.lateBy += run.all.filterNot { PLAN.inPause(it) }.take(41).associateWith { min(2) }
        assertEquals(Verdict.PROCEED, Summary.of(run.events()).verdict)
    }

    @Test
    fun `without a renewal the verdict cannot be proceed`() {
        val run = SyntheticRun()
        run.sessions.removeAt(1)
        val summary = Summary.of(run.events())
        assertEquals(Verdict.REVISE, summary.verdict)
        assertTrue(summary.reasons.any { "renewal untested" in it })
    }

    @Test
    fun `a manual renewal stops`() {
        val run = SyntheticRun()
        run.sessions += "renewal" to false
        assertEquals(Verdict.STOP, Summary.of(run.events()).verdict)
    }

    @Test
    fun `no successful read stops`() {
        val events = SyntheticRun().events().filterNot { it.type == "request" }
        assertEquals(Verdict.STOP, Summary.of(events).verdict)
    }

    @Test
    fun `an incomplete run cannot proceed`() {
        val run = SyntheticRun()
        run.complete = false
        assertEquals(Verdict.REVISE, Summary.of(run.events()).verdict)
    }

    @Test
    fun `a reference request that misses the pause does not count`() {
        val run = SyntheticRun()
        run.referenceAt = PLAN.runEnd.plus(Duration.ofHours(12))
        val summary = Summary.of(run.events())
        assertEquals(false to Verdict.REVISE, summary.referenceOk to summary.verdict)
    }

    @Test
    fun `a reference answer cut at maxCount before the pause does not count`() {
        val run = SyntheticRun()
        run.referenceOk = false
        val cut = (0L until 288L).map { PLAN.runEnd.minus(min(it + 1)) }
        val events = run.events() + run.request("reference", PLAN.runEnd, cut)
        assertEquals(false, Summary.of(events).referenceOk)
    }

    @Test
    fun `the owner's confirmation counts as a manual renewal without a login`() {
        val run = SyntheticRun()
        run.ownerFixed = true
        val summary = Summary.of(run.events())
        assertEquals(1 to Verdict.STOP, summary.manualRenewals to summary.verdict)
    }
}
