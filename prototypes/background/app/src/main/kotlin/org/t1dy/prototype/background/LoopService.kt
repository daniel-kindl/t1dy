package org.t1dy.prototype.background

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder

/**
 * The foreground-service strategy. The service keeps the process in the
 * foreground state; exact allow-while-idle alarms wake it for each slot.
 * Type `specialUse`: `dataSync` is capped at 6 hours a day on Android 15 and
 * may not start from BOOT_COMPLETED.
 */
class LoopService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Background run", NotificationManager.IMPORTANCE_LOW))
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("T1Dy background run")
            .setOngoing(true)
            .build()
        try {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } catch (refused: IllegalStateException) {
            // For example ForegroundServiceStartNotAllowedException: the record needs the kind.
            RunLog.attempts(this).append(Records.failure(System.currentTimeMillis(), "fgs_${refused.javaClass.simpleName}"))
            stopSelf()
        }
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        RunLog.attempts(this).append(Records.failure(System.currentTimeMillis(), "fgs_timeout_$fgsType"))
        stopSelf()
    }

    private companion object {
        const val CHANNEL = "run"
        const val NOTIFICATION_ID = 1
    }
}
