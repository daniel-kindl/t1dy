package org.t1dy.prototype.background

import android.app.Activity
import android.os.Bundle
import android.widget.Button

/** The full-screen intent of the escalated alarm. */
class AlarmActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(
            Button(this).apply {
                text = "T1Dy test alarm: acknowledge"
                setOnClickListener {
                    Alerts.acknowledge(this@AlarmActivity)
                    finish()
                }
            },
        )
    }
}
