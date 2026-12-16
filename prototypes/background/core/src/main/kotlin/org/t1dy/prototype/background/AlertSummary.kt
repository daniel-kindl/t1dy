package org.t1dy.prototype.background

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One line per alert step of the last run of each scenario: its delay and the Do Not Disturb state. */
object AlertSummary {
    fun render(records: List<JsonObject>): String = buildString {
        val failures = records.filter { it.field("event") == "failure" }.groupingBy { it.field("kind") }.eachCount()
        if (failures.isNotEmpty()) appendLine("failures: ${failures.toSortedMap()}")
        val starts = records.withIndex().filter { it.value.field("event") == "alert_start" }
        val last = starts.groupBy { it.value.field("scenario") }.mapValues { (_, list) -> list.last().index }
        for ((scenario, index) in last.toSortedMap()) {
            val start = records[index]
            appendLine("scenario $scenario, minute ${start.field("minuteMs")} ms")
            val events = records.drop(index + 1)
                .takeWhile { it.field("event") != "alert_start" || it.field("scenario") != scenario }
                .filter { it.field("scenario") == scenario }
            events.forEach { record ->
                    when (record.field("event")) {
                        "alert" -> appendLine(
                            "  step ${record.field("step")}: late ${record.field("time").toLong() - record.field("planned").toLong()} ms, " +
                                "escalated ${record.field("escalated")}, interruption filter ${record.field("interruptionFilter")}, " +
                                "policy access ${record.field("policyAccess")}, channel bypasses DND ${record.field("channelBypassDnd")}, " +
                                "full-screen intent ${record.field("fullScreenIntent")}, alarm volume ${record.field("alarmVolume")}",
                        )
                        "ack" -> appendLine("  acknowledged after ${record.field("time").toLong() - start.field("time").toLong()} ms")
                    }
                }
            // A step is missing when it was due before the acknowledgment, or at all without one.
            val ackTime = events.firstOrNull { it.field("event") == "ack" }?.field("time")?.toLong() ?: Long.MAX_VALUE
            val logged = events.filter { it.field("event") == "alert" }.map { it.field("step").toInt() }.toSet()
            val startTime = start.field("time").toLong()
            val minute = start.field("minuteMs").toLong()
            val missing = AlertPlan.steps[scenario].orEmpty().withIndex()
                .filter { (step, minutes) -> step !in logged && startTime + minutes * minute < ackTime }
                .map { it.index }
            if (missing.isNotEmpty()) appendLine("  missing steps: $missing")
        }
    }

    private fun JsonObject.field(key: String): String = get(key)?.jsonPrimitive?.content ?: ""
}
