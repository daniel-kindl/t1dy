package org.t1dy.prototype.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock

/** Resumes the active run after a reboot, without opening the app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val config = RunStore.load(context) ?: return
        RunLog.attempts(context).append(
            Records.boot(System.currentTimeMillis(), SystemClock.elapsedRealtime(), Device.bootCount(context)),
        )
        Runs.resume(context, config)
    }
}
