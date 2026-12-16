package org.t1dy.prototype.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import kotlin.concurrent.thread

private const val WAKE_LOCK_MS = 60_000L

/**
 * The alarm strategies. The alarm manager holds a wake lock only during
 * onReceive, so the attempt keeps its own until the fetch ends.
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val runId = intent.getLongExtra(Runs.EXTRA_RUN, -1)
        val slot = intent.getLongExtra(Runs.EXTRA_SLOT, -1)
        val pending = goAsync()
        val wakeLock = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "t1dy:attempt")
        wakeLock.acquire(WAKE_LOCK_MS)
        thread(name = "attempt-$slot") {
            try {
                Runs.attempt(context.applicationContext, runId, slot)
            } finally {
                if (wakeLock.isHeld) wakeLock.release()
                pending.finish()
            }
        }
    }
}
