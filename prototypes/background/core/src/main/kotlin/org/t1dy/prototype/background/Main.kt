package org.t1dy.prototype.background

import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.exitProcess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

private const val USAGE = """usage:
  background-summary ATTEMPTS_JSONL [--battery BATTERYSTATS_TXT --uid u0aNNN]
  background-summary alerts ALERTS_JSONL"""

private const val EXIT_USAGE = 2

fun main(args: Array<String>) {
    exitProcess(
        try {
            if (args.firstOrNull() == "alerts") {
                print(AlertSummary.render(readRecords(Path.of(args.getOrNull(1) ?: throw IllegalArgumentException("no alert log")))))
            } else {
                print(summarize(args.toList()).render())
            }
            0
        } catch (usage: IllegalArgumentException) {
            System.err.println(usage.message)
            System.err.println(USAGE)
            EXIT_USAGE
        },
    )
}

internal fun summarize(args: List<String>): Summary {
    val log = Path.of(args.firstOrNull() ?: throw IllegalArgumentException("no attempt log"))
    val options = args.drop(1).chunked(2).associate { pair ->
        require(pair.size == 2) { "option without a value: ${pair.first()}" }
        pair[0] to pair[1]
    }
    require(options.keys.all { it == "--battery" || it == "--uid" }) { "unknown option" }
    val battery = options["--battery"]?.let { file ->
        val uid = options["--uid"] ?: throw IllegalArgumentException("--battery needs --uid")
        BatteryUse.parse(Files.readString(Path.of(file)), uid)
            ?: throw IllegalArgumentException("no capacity or no line for $uid in $file")
    }
    return Summary.of(readRecords(log), battery)
}

private fun readRecords(log: Path) =
    Files.readAllLines(log).filter { it.isNotBlank() }.map { Json.parseToJsonElement(it).jsonObject }
