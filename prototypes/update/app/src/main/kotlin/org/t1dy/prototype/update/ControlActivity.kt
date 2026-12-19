package org.t1dy.prototype.update

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import org.t1dy.prototype.update.data.AppData
import org.t1dy.prototype.update.data.Fault

/**
 * Controls the prototype from adb, for example
 * `adb shell am start -n org.t1dy.prototype.update/.ControlActivity --es action update --es url <manifest>`.
 * Actions: status (default), seed (count), arm (fault: backup or migration), disarm, update (url).
 */
class ControlActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent) else show("status")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        val extras = intent.extras
        val data = AppData(filesDir)
        val message = try {
            when (extras?.getString("action") ?: "status") {
                "seed" -> {
                    Startup.run(this, "seed")
                    data.seed((extras?.getString("count") ?: "20").toInt())
                    "seeded"
                }
                "arm" -> {
                    data.arm(Fault.valueOf((extras?.getString("fault") ?: throw IllegalArgumentException("no fault")).uppercase()))
                    "armed"
                }
                "disarm" -> {
                    data.disarm()
                    "disarmed"
                }
                "update" -> {
                    val url = extras?.getString("url") ?: throw IllegalArgumentException("no url")
                    Thread { Updater.run(applicationContext, url) }.start()
                    "update started"
                }
                else -> "status"
            }
        } catch (invalid: IllegalArgumentException) {
            "error: ${invalid.message}"
        }
        show(message)
    }

    private fun show(message: String) {
        val data = AppData(filesDir)
        val outcome = Startup.run(this, "start")
        val text = buildString {
            appendLine(message)
            appendLine("version ${BuildConfig.VERSION_CODE}, schema ${data.schema()} of ${BuildConfig.SCHEMA}, startup $outcome")
            appendLine("data ${runCatching { data.fingerprint() }.getOrElse { "unreadable: $it" }}")
            appendLine("install unknown apps: ${packageManager.canRequestPackageInstalls()}")
        }
        // The tag lets a script match this status to its own request, not to an earlier one.
        data.event("status", "tag" to intent?.getStringExtra("tag"), "text" to text.trim())
        setContentView(TextView(this).apply {
            this.text = text
            setPadding(PADDING, PADDING, PADDING, PADDING)
        })
    }

    private companion object {
        const val PADDING = 48
    }
}
