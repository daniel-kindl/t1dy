package org.t1dy.prototype.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Runs the migration of the new version right after the update, without opening the app. */
class ReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        Thread {
            try {
                Startup.run(context, "package_replaced")
            } finally {
                pending.finish()
            }
        }.start()
    }
}
