package org.t1dy.prototype.background

import android.app.AlarmManager
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Each strategy, with the local fake source and an accelerated 15-second
 * schedule, logs an attempt with its planned and actual time for each slot.
 */
@RunWith(AndroidJUnit4::class)
class StrategyTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val interval = 15_000L
    private val slots = 4

    @Before
    fun setUp() {
        shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        shell("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
        Runs.stop(context, log = false)
        File(context.filesDir, "out/attempts.jsonl").delete()
    }

    @After
    fun tearDown() = Runs.stop(context, log = false)

    @Test
    fun workManager() = check(Strategy.WORK_MANAGER)

    @Test
    fun foregroundService() = check(Strategy.FOREGROUND_SERVICE)

    @Test
    fun alarmClock() = check(Strategy.ALARM_CLOCK)

    @Test
    fun aWakeOfAnEarlierRunIsIgnored() {
        Runs.start(context, Strategy.ALARM_CLOCK, interval, Source.LOCAL, "", firstDelayMs = 60_000)
        val earlier = RunStore.load(context)!!.runId
        Thread.sleep(5)
        Runs.start(context, Strategy.ALARM_CLOCK, interval, Source.LOCAL, "", firstDelayMs = 60_000)
        val current = RunStore.load(context)!!.runId

        Runs.attempt(context, earlier, 8)
        assertEquals(0, RunLog.attempts(context).read().count { it.string("event") == "attempt" })
        assertEquals(-1L, RunStore.load(context)!!.lastSlot)

        Runs.attempt(context, current, 0)
        assertEquals(1, RunLog.attempts(context).read().count { it.string("event") == "attempt" })
    }

    @Test
    fun aRepeatedWakeOfAClaimedSlotReschedulesTheChain() {
        Runs.start(context, Strategy.ALARM_CLOCK, interval, Source.LOCAL, "", firstDelayMs = 60_000)
        val run = RunStore.load(context)!!
        // A process death after the claim of slot 0 and before its successor was scheduled.
        RunStore.claim(context, run.runId, 0)
        Runs.cancelScheduled(context)
        val alarms = context.getSystemService(AlarmManager::class.java)
        assertTrue(alarms.nextAlarmClock?.showIntent?.creatorPackage != context.packageName)

        Runs.attempt(context, run.runId, 0)

        val next = alarms.nextAlarmClock!!
        assertEquals(context.packageName, next.showIntent.creatorPackage)
        assertEquals(run.schedule.plannedAt(1), next.triggerTime)
        assertEquals(0, RunLog.attempts(context).read().count { it.string("event") == "attempt" })
    }

    @Test
    fun aRecreatedControlActivityDoesNotRestartTheRun() {
        val start = Intent(context, ControlActivity::class.java)
            .putExtra("action", "start")
            .putExtra("strategy", Strategy.ALARM_CLOCK.name)
        ActivityScenario.launch<ControlActivity>(start).use { scenario ->
            val runId = RunStore.load(context)!!.runId
            scenario.recreate()
            assertEquals(runId, RunStore.load(context)!!.runId)
            assertEquals(1, RunLog.attempts(context).read().count { it.string("event") == "start" })
        }
    }

    private fun check(strategy: Strategy) {
        Runs.start(context, strategy, interval, Source.LOCAL, "", firstDelayMs = 5_000)
        val deadline = System.currentTimeMillis() + interval * (slots + 3)
        while (results().size < slots && System.currentTimeMillis() < deadline) Thread.sleep(500)
        Runs.stop(context)

        val records = RunLog.attempts(context).read()
        val start = records.single { it.string("event") == "start" }
        assertEquals(strategy.name, start.string("strategy"))
        val attempts = records.filter { it.string("event") == "attempt" }.take(slots)
        assertEquals((0L until slots).toList(), attempts.map { it.long("slot") })
        attempts.forEach { attempt ->
            val planned = start.long("startMs") + attempt.long("slot") * interval
            assertEquals(planned, attempt.long("planned"))
            val late = attempt.long("time") - planned
            assertTrue("$strategy slot ${attempt.long("slot")} late by $late ms", late in -EARLY_TOLERANCE_MS until interval)
        }
        assertTrue(results().take(slots).all { it.getValue("ok").jsonPrimitive.boolean })
    }

    private fun results() = RunLog.attempts(context).read().filter { it.string("event") == "result" }

    private fun shell(command: String) {
        instrumentation.uiAutomation.executeShellCommand(command).close()
    }

    private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content

    private fun JsonObject.long(key: String) = getValue(key).jsonPrimitive.long
}
