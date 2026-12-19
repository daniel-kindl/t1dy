package org.t1dy.prototype.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import org.t1dy.prototype.update.data.AppData

/** Receives the installer session status; on PENDING_USER_ACTION it shows the system confirmation. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val data = AppData(context.filesDir)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val session = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            data.event("user_action_requested", "session" to session)
            val confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) ?: return
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        data.event(
            if (status == PackageInstaller.STATUS_SUCCESS) "install_success" else "install_failed",
            "session" to session,
            "status" to status,
            "message" to intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE),
            "versionCode" to BuildConfig.VERSION_CODE,
        )
    }
}
