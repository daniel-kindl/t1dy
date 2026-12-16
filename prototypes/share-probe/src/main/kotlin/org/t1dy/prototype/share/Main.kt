package org.t1dy.prototype.share

import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.Instant
import kotlin.system.exitProcess

private const val USAGE = """usage:
  share-probe smoke --username-file FILE --password-file FILE [--region ous|us]
  share-probe run --out DIR --username-file FILE --password-file FILE [--region ous|us]
                  [--hours 72] [--pause-after-hours 58] [--owner-fixed]
  share-probe fake --out DIR
  share-probe summary DIR"""

private const val EXIT_USAGE = 2
private const val EXIT_FAILED = 1
private const val DEFAULT_HOURS = 72L
private const val DEFAULT_PAUSE_AFTER_HOURS = 58L

fun main(args: Array<String>) {
    exitProcess(
        try {
            dispatch(args.toList())
        } catch (usage: IllegalArgumentException) {
            System.err.println(usage.message)
            System.err.println(USAGE)
            EXIT_USAGE
        },
    )
}

internal fun dispatch(args: List<String>): Int {
    val command = args.firstOrNull() ?: throw IllegalArgumentException("no command")
    val options = Options(args.drop(1))
    return when (command) {
        "smoke" -> smoke(options)
        "run" -> run(options)
        "fake" -> fake(options)
        "summary" -> {
            print(Summary.of(EventLog.read(Path.of(options.positional()).resolve(EventLog.FILE_NAME))).render())
            0
        }
        else -> throw IllegalArgumentException("unknown command: $command")
    }
}

/** Login, latest reading, 24-hour backfill. Prints counts and ages only. */
private fun smoke(options: Options): Int {
    val client = ShareClient(HttpTransport(options.region().baseUrl), options.credentials())
    return try {
        client.login()
        println("login: ok")
        val latest = client.readings(10, 1)
        println("latest: ${latest.size} sample(s)" + latest.firstOrNull()?.let { ", age ${age(it)}" }.orEmpty())
        val day = client.readings(ShareClient.MAX_MINUTES, ShareClient.MAX_COUNT)
        println("backfill 24 h: ${day.size} sample(s)" + day.lastOrNull()?.let { ", oldest age ${age(it)}" }.orEmpty())
        0
    } catch (failure: ShareException) {
        System.err.println("FAIL: ${failure.message}")
        EXIT_FAILED
    }
}

private fun run(options: Options): Int {
    val out = Path.of(options.value("--out"))
    val plan = RunPlan.create(
        Instant.now(),
        options.value("--hours", "$DEFAULT_HOURS").toLong(),
        options.value("--pause-after-hours", "$DEFAULT_PAUSE_AFTER_HOURS").toLong(),
    )
    val client = ShareClient(HttpTransport(options.region().baseUrl), options.credentials())
    val code = Probe(client, EventLog(out.resolve(EventLog.FILE_NAME)), SystemClock, plan).run(options.flag("--owner-fixed"))
    if (code == Probe.EXIT_OWNER) System.err.println("stopped: the owner must act, see $out/${EventLog.FILE_NAME}")
    return code
}

/** A 72-hour run against the synthetic server, in seconds of real time. */
private fun fake(options: Options): Int {
    val out = Path.of(options.value("--out"))
    val start = Instant.parse("2026-01-05T00:00:00Z")
    val clock = VirtualClock(start)
    val share = FakeShare(clock, start.minus(Duration.ofDays(1)), missing = setOf(400L, 401L, 700L))
    val client = ShareClient(share, Credentials("fake-user", "fake-password"))
    val code = Probe(client, EventLog(out.resolve(EventLog.FILE_NAME)), clock, RunPlan.create(start, DEFAULT_HOURS, DEFAULT_PAUSE_AFTER_HOURS)).run()
    print(Summary.of(EventLog.read(out.resolve(EventLog.FILE_NAME))).render())
    return code
}

private fun age(sample: Instant): String = "${Duration.between(sample, Instant.now()).toSeconds()} s"

private class Options(private val args: List<String>) {
    fun value(name: String, default: String? = null): String {
        val index = args.indexOf(name)
        return if (index >= 0 && index + 1 < args.size) args[index + 1] else default ?: throw IllegalArgumentException("missing $name")
    }

    fun flag(name: String): Boolean = name in args

    fun positional(): String = args.firstOrNull { !it.startsWith("--") } ?: throw IllegalArgumentException("missing DIR")

    fun region(): Region = when (value("--region", "ous")) {
        "ous" -> Region.OUS
        "us" -> Region.US
        else -> throw IllegalArgumentException("unknown region")
    }

    /** Each file holds one value; a final newline is dropped. The values are never printed. */
    fun credentials(): Credentials = Credentials(read("--username-file"), read("--password-file"))

    private fun read(name: String): String = Files.readString(Path.of(value(name))).trimEnd('\n', '\r')
}
