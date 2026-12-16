package org.t1dy.prototype.background

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager

/**
 * The alert check of P2. Each scenario posts its steps at the spec times
 * (Q5, AC-006) from the scenario start; the last step of the critical
 * scenarios is the escalated alarm that must sound in Do Not Disturb.
 */
object Alerts {
    const val ACTION_STEP = "org.t1dy.prototype.background.ALERT_STEP"
    const val ACTION_ACK = "org.t1dy.prototype.background.ALERT_ACK"
    private const val ALERTS_CHANNEL = "alerts"
    private const val CRITICAL_CHANNEL = "critical"
    private const val NOTIFICATION_ID = 10
    private const val PREFS = "alert"

    /** Minutes from the scenario start; the escalated step is the last one of a critical scenario. */
    val scenarios = mapOf(
        "low" to listOf(0L),
        "urgent_low" to listOf(0L, 5L, 10L),
        "stale" to listOf(20L, 35L, 50L),
    )

    private fun escalated(scenario: String, step: Int) = scenario != "low" && step == scenarios.getValue(scenario).lastIndex

    fun start(context: Context, scenario: String, minuteMs: Long) {
        require(scenario in scenarios) { "unknown scenario $scenario" }
        createChannels(context)
        val now = System.currentTimeMillis()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("scenario", scenario)
            .putLong("startMs", now)
            .putLong("minuteMs", minuteMs)
            .putBoolean("acked", false)
            .commit()
        RunLog.alerts(context).append(AlertRecords.start(scenario, now, minuteMs))
        schedule(context, 0)
    }

    fun step(context: Context, step: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val scenario = prefs.getString("scenario", null) ?: return
        if (prefs.getBoolean("acked", false)) return
        val steps = scenarios.getValue(scenario)
        val planned = prefs.getLong("startMs", 0) + steps[step] * prefs.getLong("minuteMs", 0)
        val escalate = escalated(scenario, step)
        post(context, scenario, step, escalate)
        RunLog.alerts(context).append(AlertRecords.step(scenario, step, planned, System.currentTimeMillis(), escalate, state(context)))
        if (step < steps.lastIndex) schedule(context, step + 1)
    }

    fun acknowledge(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val scenario = prefs.getString("scenario", null) ?: return
        prefs.edit().putBoolean("acked", true).commit()
        context.getSystemService(AlarmManager::class.java).cancel(stepIntent(context, 0))
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        RunLog.alerts(context).append(AlertRecords.ack(scenario, System.currentTimeMillis()))
    }

    private fun schedule(context: Context, step: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val scenario = prefs.getString("scenario", null) ?: return
        val planned = prefs.getLong("startMs", 0) + scenarios.getValue(scenario)[step] * prefs.getLong("minuteMs", 0)
        val alarms = context.getSystemService(AlarmManager::class.java)
        if (!alarms.canScheduleExactAlarms()) {
            RunLog.alerts(context).append(Records.failure(System.currentTimeMillis(), "exact_alarm_denied"))
            return
        }
        val show = PendingIntent.getActivity(context, 0, Intent(context, ControlActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        alarms.setAlarmClock(AlarmManager.AlarmClockInfo(planned, show), stepIntent(context, step))
    }

    private fun stepIntent(context: Context, step: Int): PendingIntent = PendingIntent.getBroadcast(
        context,
        1,
        Intent(context, AlertReceiver::class.java).setAction(ACTION_STEP).putExtra("step", step),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun post(context: Context, scenario: String, step: Int, escalate: Boolean) {
        val ack = PendingIntent.getBroadcast(
            context,
            2,
            Intent(context, AlertReceiver::class.java).setAction(ACTION_ACK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = Notification.Builder(context, if (escalate) CRITICAL_CHANNEL else ALERTS_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("T1Dy test alert: $scenario")
            .setContentText(if (escalate) "Escalated alarm, step ${step + 1}" else "Step ${step + 1}")
            .setCategory(if (escalate) Notification.CATEGORY_ALARM else Notification.CATEGORY_REMINDER)
            .addAction(Notification.Action.Builder(null, "Acknowledge", ack).build())
        if (escalate) {
            val fullScreen = PendingIntent.getActivity(
                context,
                3,
                Intent(context, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE,
            )
            builder.setFullScreenIntent(fullScreen, true)
        }
        val notification = builder.build()
        if (escalate) notification.flags = notification.flags or Notification.FLAG_INSISTENT
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(ALERTS_CHANNEL, "Test alerts", NotificationManager.IMPORTANCE_HIGH))
        val critical = NotificationChannel(CRITICAL_CHANNEL, "Test critical alarms", NotificationManager.IMPORTANCE_HIGH)
        critical.setSound(
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
        )
        critical.setBypassDnd(true)
        manager.createNotificationChannel(critical)
    }

    private fun state(context: Context): AlertState {
        val manager = context.getSystemService(NotificationManager::class.java)
        return AlertState(
            interruptionFilter = manager.currentInterruptionFilter,
            policyAccess = manager.isNotificationPolicyAccessGranted,
            channelBypassDnd = manager.getNotificationChannel(CRITICAL_CHANNEL)?.canBypassDnd() == true,
            fullScreenIntent = manager.canUseFullScreenIntent(),
            alarmVolume = context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM),
        )
    }
}
