package org.t1dy.prototype.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Alerts.ACTION_STEP -> Alerts.step(context, intent.getIntExtra("step", 0))
            Alerts.ACTION_ACK -> Alerts.acknowledge(context)
        }
    }
}
