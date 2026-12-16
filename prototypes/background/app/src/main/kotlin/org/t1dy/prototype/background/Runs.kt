package org.t1dy.prototype.background

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

/** Starts and stops runs, schedules slots per strategy and makes each attempt. */
object Runs {
    const val EXTRA_SLOT = "slot"
    const val EXTRA_RUN = "run"
    private const val WORK_TAG = "fetch"
    private const val FIRST_SLOT_DELAY_MS = 60_000L

    fun start(context: Context, strategy: Strategy, intervalMs: Long, source: String, url: String, firstDelayMs: Long = FIRST_SLOT_DELAY_MS) {
        stop(context, log = RunStore.load(context) != null)
        val now = System.currentTimeMillis()
        val schedule = Schedule(now + firstDelayMs, intervalMs)
        val config = RunConfig(now, strategy, schedule, source, url, lastSlot = -1)
        RunStore.save(context, config)
        RunLog.attempts(context).append(Records.start(now, strategy, schedule, source))
        resume(context, config)
    }

    /** Called at start and after a reboot: brings the strategy up and schedules the next slot. */
    fun resume(context: Context, config: RunConfig) {
        if (config.strategy == Strategy.FOREGROUND_SERVICE) {
            try {
                context.startForegroundService(Intent(context, LoopService::class.java))
            } catch (refused: IllegalStateException) {
                // For example ForegroundServiceStartNotAllowedException at boot. The record needs the
                // kind, and the alarm chain still runs, so the summary marks the strategy as not valid.
                RunLog.attempts(context).append(Records.failure(System.currentTimeMillis(), "fgs_start_${refused.javaClass.simpleName}"))
            }
        }
        scheduleNext(context, config, config.lastSlot)
    }

    /** Cancels the pending wake of every strategy. */
    internal fun cancelScheduled(context: Context) {
        WorkManager.getInstance(context).cancelAllWorkByTag(WORK_TAG)
        context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context, 0, 0))
    }

    fun stop(context: Context, log: Boolean = true) {
        cancelScheduled(context)
        context.stopService(Intent(context, LoopService::class.java))
        RunStore.clear(context)
        if (log) RunLog.attempts(context).append(Records.stop(System.currentTimeMillis()))
    }

    /**
     * One attempt for [slot] of run [runId]: schedule the next slot, claim this one, log it, then
     * fetch. The successor is scheduled before the claim, and again on a repeated wake of a
     * claimed slot, so a process death at any point cannot end the chain. Scheduling the same
     * successor twice replaces it (alarms) or keeps the pending request (WorkManager).
     */
    fun attempt(context: Context, runId: Long, slot: Long) {
        val current = RunStore.load(context) ?: return
        if (runId != current.runId) return
        scheduleNext(context, current, maxOf(slot, current.lastSlot))
        val config = RunStore.claim(context, runId, slot) ?: return
        val log = RunLog.attempts(context)
        val started = System.currentTimeMillis()
        log.append(Records.attempt(slot, config.schedule.plannedAt(slot), started, Device.state(context)))
        val kind = try {
            Source.of(config).fetch()
        } catch (unexpected: RuntimeException) {
            // A prototype logs the failure kind and keeps the chain alive.
            "crash_${unexpected.javaClass.simpleName}"
        }
        val finished = System.currentTimeMillis()
        log.append(Records.result(slot, finished, kind == "ok", kind, finished - started))
    }

    private fun scheduleNext(context: Context, config: RunConfig, afterSlot: Long) {
        val now = System.currentTimeMillis()
        val slot = config.schedule.nextSlot(afterSlot, now)
        val planned = config.schedule.plannedAt(slot)
        when (config.strategy) {
            Strategy.WORK_MANAGER -> {
                val request = OneTimeWorkRequestBuilder<FetchWorker>()
                    .setInitialDelay((planned - now).coerceAtLeast(0), TimeUnit.MILLISECONDS)
                    .setInputData(workDataOf(EXTRA_RUN to config.runId, EXTRA_SLOT to slot))
                    .addTag(WORK_TAG)
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork("fetch-${config.runId}-$slot", ExistingWorkPolicy.KEEP, request)
            }
            Strategy.FOREGROUND_SERVICE, Strategy.ALARM_CLOCK -> scheduleAlarm(context, config, slot, planned)
        }
    }

    private fun scheduleAlarm(context: Context, config: RunConfig, slot: Long, planned: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        if (!alarms.canScheduleExactAlarms()) {
            RunLog.attempts(context).append(Records.failure(System.currentTimeMillis(), "exact_alarm_denied"))
            return
        }
        val intent = alarmIntent(context, config.runId, slot)
        if (config.strategy == Strategy.ALARM_CLOCK) {
            alarms.setAlarmClock(AlarmManager.AlarmClockInfo(planned, showIntent(context)), intent)
        } else {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, planned, intent)
        }
    }

    /** One pending intent for all slots, so a new alarm replaces the old one. */
    private fun alarmIntent(context: Context, runId: Long, slot: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, AlarmReceiver::class.java).putExtra(EXTRA_RUN, runId).putExtra(EXTRA_SLOT, slot),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun showIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, ControlActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE,
    )
}
