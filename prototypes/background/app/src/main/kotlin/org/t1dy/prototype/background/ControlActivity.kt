package org.t1dy.prototype.background

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.TextView

/**
 * Controls the prototype from adb, for example
 * `adb shell am start -n org.t1dy.prototype.background/.ControlActivity --es action start --es strategy ALARM_CLOCK`.
 * Actions: start (strategy, interval seconds, delay seconds to slot 0, source, url), stop,
 * alert (scenario, minute ms), ack, status.
 */
class ControlActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A recreated activity gets its first intent again; running it twice would restart the run.
        if (savedInstanceState == null) handle(intent) else show("status")
    }

    // A second `am start` while this activity is on top arrives here, not in onCreate.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        val extras = intent.extras
        val message = try {
            when (extras?.getString("action") ?: "status") {
                "start" -> {
                    val strategy = Strategy.valueOf(extras?.getString("strategy") ?: throw IllegalArgumentException("no strategy"))
                    val interval = (extras.getString("interval") ?: "300").toLong()
                    require(interval >= MIN_INTERVAL_SECONDS) { "interval below $MIN_INTERVAL_SECONDS s" }
                    val source = extras.getString("source") ?: Source.HTTP
                    require(source == Source.HTTP || source == Source.LOCAL) { "unknown source $source" }
                    val delay = (extras.getString("delay") ?: "60").toLong()
                    require(delay >= 0) { "negative delay" }
                    Runs.start(this, strategy, interval * 1000, source, extras.getString("url") ?: Source.DEFAULT_URL, delay * 1000)
                    "started $strategy"
                }
                "stop" -> {
                    Runs.stop(this)
                    "stopped"
                }
                "alert" -> {
                    val scenario = extras?.getString("scenario") ?: throw IllegalArgumentException("no scenario")
                    Alerts.start(this, scenario, (extras.getString("minute") ?: "60000").toLong())
                    "alert $scenario started"
                }
                "ack" -> {
                    Alerts.acknowledge(this)
                    "acknowledged"
                }
                else -> "status"
            }
        } catch (invalid: IllegalArgumentException) {
            "error: ${invalid.message}"
        }
        show(message)
    }

    private fun show(message: String) {
        val run = RunStore.load(this)
        setContentView(
            TextView(this).apply {
                text = buildString {
                    appendLine(message)
                    appendLine("run: ${run?.let { "${it.strategy}, last slot ${it.lastSlot}, source ${it.source}" } ?: "none"}")
                    Device.permissions(this@ControlActivity).forEach { (name, granted) -> appendLine("$name: $granted") }
                }
                setPadding(PADDING, PADDING, PADDING, PADDING)
            },
        )
    }

    private companion object {
        const val MIN_INTERVAL_SECONDS = 10L
        const val PADDING = 48
    }
}
