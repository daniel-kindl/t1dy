package org.t1dy.prototype.update.wear

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import org.t1dy.prototype.update.data.AppData
import org.t1dy.prototype.update.data.Backup
import org.t1dy.prototype.update.data.Fault
import org.t1dy.prototype.update.data.Migration
import org.t1dy.prototype.update.data.Outcome
import java.io.IOException

/**
 * The watch side of the update check, driven from adb. The host verifies and installs the APK over
 * ADB; this app makes the pre-update backup (action backup) and migrates on its next start.
 * Actions: status (default), seed (count), arm (fault), disarm, backup.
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
                    migrate(data)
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
                "backup" -> try {
                    val backup = Backup.create(data, BuildConfig.VERSION_CODE.toLong())
                    data.event("backup_ok", "file" to backup.file.name, "fingerprint" to backup.fingerprint)
                    "backup ok"
                } catch (failed: IOException) {
                    data.event("backup_failed", "error" to failed.message)
                    "backup failed"
                }
                else -> "status"
            }
        } catch (invalid: IllegalArgumentException) {
            "error: ${invalid.message}"
        }
        show(message)
    }

    private fun migrate(data: AppData): Outcome {
        val outcome = Migration.run(data, BuildConfig.SCHEMA)
        if (outcome !is Outcome.Current) data.event("migration", "versionCode" to BuildConfig.VERSION_CODE, "outcome" to outcome)
        return outcome
    }

    private fun show(message: String) {
        val data = AppData(filesDir)
        val outcome = migrate(data)
        val text = buildString {
            appendLine(message)
            appendLine("version ${BuildConfig.VERSION_CODE}, schema ${data.schema()} of ${BuildConfig.SCHEMA}, startup $outcome")
            appendLine("data ${runCatching { data.fingerprint() }.getOrElse { "unreadable: $it" }}")
        }
        // The tag lets a script match this status to its own request, not to an earlier one.
        data.event("status", "tag" to intent?.getStringExtra("tag"), "text" to text.trim())
        setContentView(TextView(this).apply {
            this.text = text
            setPadding(PADDING, PADDING, PADDING, PADDING)
        })
    }

    private companion object {
        const val PADDING = 24
    }
}
