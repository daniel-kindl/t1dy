package org.t1dy.prototype.share

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import org.junit.jupiter.api.io.TempDir

private val START: Instant = Instant.parse("2026-01-05T00:00:00Z")
private val plan = RunPlan.create(START, 72, 58)

/** Stands in for a crash of the probe process. */
private class Crash : RuntimeException()

class ProbeTest {
    @TempDir
    lateinit var dir: Path

    private val clock = VirtualClock(START)
    private val log by lazy { EventLog(dir.resolve(EventLog.FILE_NAME)) }

    private fun share(lifetime: Duration = Duration.ofDays(30)) =
        FakeShare(clock, START.minus(Duration.ofDays(1)), sessionLifetime = lifetime)

    private fun probe(transport: Transport, password: String = "fake-password") =
        Probe(ShareClient(transport, Credentials("fake-user", password)), log, clock, plan)

    private fun reads(share: FakeShare) = share.requests.filter { it.second == ShareClient.READ }
    private fun events(type: String) = log.read().filter { it.type == type }
    private fun requests(name: String) = events("request").filter { it.string("request") == name }

    @Test
    fun `a full run keeps the request budget`() {
        val share = share()
        assertEquals(0, probe(share).run())
        val polls = plan.pollTimes()
        assertEquals(polls.size + 2, reads(share).size)
        assertEquals(polls, requests("poll").map { it.instant("at") })
        assertEquals(listOf(plan.pauseEnd), requests("gap").map { it.instant("at") })
        assertEquals(listOf(plan.runEnd), requests("reference").map { it.instant("at") })
        assertTrue(reads(share).none { plan.inPause(it.first) })
        val pollTimes = reads(share).map { it.first }.distinct()
        assertTrue(pollTimes.zipWithNext().all { (a, b) -> Duration.between(a, b) >= RunPlan.POLL_INTERVAL })
        assertEquals(2, share.requests.count { it.second != ShareClient.READ })
        assertEquals(1, events("end").size)
    }

    @Test
    fun `an expired session is renewed once and the read repeated once`() {
        val share = share(lifetime = Duration.ofHours(24))
        assertEquals(0, probe(share).run())
        val renewals = events("session").filter { it.string("kind") == "renewal" }
        assertEquals(2, renewals.size)
        assertTrue(renewals.all { (it["automatic"] as JsonPrimitive).boolean })
        assertEquals(plan.pollTimes().size + 2 + renewals.size, reads(share).size)
        assertEquals(renewals.size, share.requests.count { it.second == ShareClient.LOGIN } - 1)
    }

    @Test
    fun `a wrong password stops the probe after one request`() {
        val share = share()
        assertEquals(Probe.EXIT_OWNER, probe(share, password = "wrong").run())
        assertEquals(1, share.requests.size)
        assertEquals("AUTH_FAILED", events("stop").single().string("reason"))
    }

    @Test
    fun `after a stop only the owner's confirmation starts the probe again`() {
        assertEquals(Probe.EXIT_OWNER, probe(share(), password = "wrong").run())
        val blocked = share()
        assertEquals(Probe.EXIT_OWNER, probe(blocked).run())
        assertTrue(blocked.requests.isEmpty())
        assertEquals(0, probe(share()).run(ownerFixed = true))
        val session = events("session").first()
        assertEquals("renewal", session.string("kind"))
        assertFalse((session["automatic"] as JsonPrimitive).boolean)
    }

    @Test
    fun `a renewal that hits the attempt limit stops the probe`() {
        val share = share(lifetime = Duration.ofHours(1))
        val probe = probe(Transport { endpoint, query, body ->
            if (endpoint == ShareClient.LOGIN && share.requests.isNotEmpty()) {
                share.requests += clock.now() to endpoint
                HttpResponse(500, """{"Code":"SSO_AuthenticateMaxAttemptsExceeded"}""")
            } else {
                share.post(endpoint, query, body)
            }
        })
        assertEquals(Probe.EXIT_OWNER, probe.run())
        assertEquals("MAX_ATTEMPTS", events("stop").single().string("reason"))
        val stoppedAt = events("stop").single().instant("at")
        assertTrue(share.requests.none { it.first > stoppedAt })
    }

    @Test
    fun `a failed poll is not retried in its slot`() {
        val share = share()
        var failures = 0
        val probe = probe(Transport { endpoint, query, body ->
            if (endpoint == ShareClient.READ && clock.now() == START.plus(Duration.ofHours(1)) && failures++ == 0) {
                throw IOException("synthetic")
            }
            share.post(endpoint, query, body)
        })
        assertEquals(0, probe.run())
        val failed = requests("poll").filterNot { (it["ok"] as JsonPrimitive).boolean }
        assertEquals(listOf("NETWORK"), failed.map { it.string("failure") })
        assertEquals(1, failures)
        assertEquals(plan.pollTimes().size + 1, reads(share).size)
    }

    @Test
    fun `a network failure at login skips the slot and logs in at the next one`() {
        val share = share()
        val probe = probe(Transport { endpoint, query, body ->
            if (clock.now() == START) throw IOException("synthetic")
            share.post(endpoint, query, body)
        })
        assertEquals(0, probe.run())
        assertEquals(1, events("skipped").size)
        assertEquals("start", events("session").first().string("kind"))
        assertEquals(START.plus(RunPlan.POLL_INTERVAL), events("session").first().instant("at"))
    }

    @Test
    fun `a restart resumes the plan without repeating the gap request`() {
        val share = share()
        val crashAt = plan.pauseEnd.plus(Duration.ofHours(2))
        val crashing = probe(Transport { endpoint, query, body ->
            if (clock.now() >= crashAt) throw Crash()
            share.post(endpoint, query, body)
        })
        runCatching { crashing.run() }.onSuccess { error("expected a crash") }
        clock.current = crashAt.plus(Duration.ofMinutes(12))
        assertEquals(0, probe(share).run())
        assertEquals(1, requests("gap").size)
        assertEquals(1, requests("reference").size)
        assertEquals(listOf("start", "restart"), events("session").map { it.string("kind") })
        assertEquals(1, events("run").size)
        val polls = requests("poll").map { it.instant("at") }
        assertEquals(polls.distinct(), polls)
    }

    @Test
    fun `the log holds no credential, ID or glucose value`() {
        val share = share(lifetime = Duration.ofHours(24))
        probe(share).run()
        val text = Files.readString(log.file)
        listOf("fake-user", "fake-password", "Value", "Trend").forEach { assertFalse(it in text, it) }
        assertFalse(Regex("[0-9a-f]{8}-[0-9a-f]{4}-").containsMatchIn(text), "an ID in the log")
        assertTrue(log.read().all { event: JsonObject -> event.keys.all { it in ALLOWED_KEYS } })
    }

    @Test
    fun `setup time before the loop does not lose the first poll`() {
        clock.current = START.plusSeconds(1)
        assertEquals(0, probe(share()).run())
        assertEquals(START.plusSeconds(1), requests("poll").first().instant("at"))
    }

    @Test
    fun `missed slots after a suspension are skipped, not caught up`() {
        val share = share()
        val wake = START.plus(Duration.ofHours(1))
        var jumped = false
        // The host sleeps for 20 minutes right after the poll at the wake time.
        val probe = probe(Transport { endpoint, query, body ->
            val response = share.post(endpoint, query, body)
            if (!jumped && clock.now() == wake) {
                jumped = true
                clock.current = wake.plus(Duration.ofMinutes(20))
            }
            response
        })
        assertEquals(0, probe.run())
        val sent = reads(share).map { it.first }.filter { it < plan.pauseStart }
        assertTrue(sent.zipWithNext().all { (a, b) -> Duration.between(a, b) >= RunPlan.POLL_INTERVAL }, "back-to-back polls")
        assertEquals(1, sent.count { it > wake && it <= wake.plus(Duration.ofMinutes(20)) })
    }

    @Test
    fun `a gap request cut off by a crash is not sent again`() {
        val share = share()
        val crashing = probe(Transport { endpoint, query, body ->
            if (endpoint == ShareClient.READ && clock.now() == plan.pauseEnd) throw Crash()
            share.post(endpoint, query, body)
        })
        runCatching { crashing.run() }.onSuccess { error("expected a crash") }
        assertEquals(0, probe(share).run())
        assertTrue(requests("gap").isEmpty())
        assertEquals(1, events("attempt").count { it.string("request") == "gap" })
        assertTrue(share.requests.none { it.first > plan.pauseEnd && it.first < plan.pauseEnd.plus(RunPlan.POLL_INTERVAL) })
    }

    @Test
    fun `a crash loop at login sends at most one login per slot`() {
        val share = share()
        repeat(3) {
            assertFailsWith<Crash> {
                probe(Transport { endpoint, query, body ->
                    if (endpoint == ShareClient.AUTHENTICATE) {
                        share.requests += clock.now() to endpoint
                        throw Crash()
                    }
                    share.post(endpoint, query, body)
                }).run()
            }
        }
        val logins = share.requests.filter { it.second == ShareClient.AUTHENTICATE }.map { it.first }
        assertEquals(3, logins.size)
        assertTrue(logins.zipWithNext().all { (a, b) -> Duration.between(a, b) >= RunPlan.POLL_INTERVAL })
    }

    @Test
    fun `a restart too late for the reference window does not send it`() {
        val share = share()
        val crashing = probe(Transport { endpoint, query, body ->
            if (clock.now() >= plan.runEnd) throw Crash()
            share.post(endpoint, query, body)
        })
        assertFailsWith<Crash> { crashing.run() }
        clock.current = plan.runEnd.plus(Duration.ofHours(12))
        val sentBefore = share.requests.size
        assertEquals(0, probe(share).run())
        assertEquals(sentBefore, share.requests.size)
    }

    @Test
    fun `the owner's confirmation survives a crash before the login`() {
        assertEquals(Probe.EXIT_OWNER, probe(share(), password = "wrong").run())
        assertFailsWith<Crash> { probe(Transport { _, _, _ -> throw Crash() }).run(ownerFixed = true) }
        assertEquals(0, probe(share()).run())
        assertEquals(1, events("owner_fixed").size)
        assertEquals(1, Summary.of(log.read()).manualRenewals)
    }

    @Test
    fun `a crash between an account failure and the stop event still blocks a restart`() {
        val share = share()
        val exit = probe(Transport { endpoint, query, body ->
            if (endpoint == ShareClient.AUTHENTICATE) {
                share.requests += clock.now() to endpoint
                HttpResponse(500, """{"Code":"SSO_AuthenticateMaxAttemptsExceeded"}""")
            } else {
                share.post(endpoint, query, body)
            }
        }).run()
        assertEquals(Probe.EXIT_OWNER, exit)
        // Cut the log back to the logged failure, as a crash before the stop event would leave it.
        val kept = Files.readAllLines(log.file).takeWhile { "\"stop\"" !in it }
        Files.write(log.file, kept)
        val after = share()
        assertEquals(Probe.EXIT_OWNER, probe(after).run())
        assertTrue(after.requests.isEmpty())
    }

    @Test
    fun `a failed login at the gap request skips the poll of that slot`() {
        val share = share(lifetime = Duration.ofHours(1))
        val probe = probe(Transport { endpoint, query, body ->
            if (endpoint == ShareClient.LOGIN && clock.now() == plan.pauseEnd) {
                share.requests += clock.now() to endpoint
                throw IOException("synthetic")
            }
            share.post(endpoint, query, body)
        })
        assertEquals(0, probe.run())
        assertEquals(1, share.requests.count { it.first == plan.pauseEnd && it.second == ShareClient.LOGIN })
        assertTrue(requests("poll").none { it.instant("at") == plan.pauseEnd })
    }

    private companion object {
        val ALLOWED_KEYS = setOf(
            "type", "at", "runStart", "runEnd", "pauseStart", "pauseEnd", "pollMinutes", "pollMaxCount",
            "resumed", "kind", "automatic", "request", "ok", "minutes", "maxCount", "samples", "failure", "status", "code", "reason",
        )
    }
}
