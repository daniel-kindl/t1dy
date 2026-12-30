package org.t1dy.share

import kotlinx.coroutines.test.runTest
import org.t1dy.core.GlucoseSource
import org.t1dy.core.Intake
import org.t1dy.core.MilligramsPerDeciliter
import org.t1dy.core.SourceFailure
import org.t1dy.core.SourceId
import org.t1dy.core.SourceResult
import org.t1dy.core.SourceSample
import org.t1dy.core.Trend
import java.io.IOException
import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

private const val ACCOUNT = "11111111-2222-3333-4444-555555555555"
private const val SESSION = "66666666-7777-8888-9999-000000000000"
private const val NOBODY = "00000000-0000-0000-0000-000000000000"
private const val SAMPLE_MILLIS = 1_767_571_500_000
private val WINDOW: Duration = Duration.ofHours(3)

private class ScriptedTransport(
    vararg answers: HttpAnswer,
) : Transport {
    val answers = ArrayDeque(answers.toList())
    val endpoints = mutableListOf<String>()
    val queries = mutableListOf<Map<String, String>>()
    val bodies = mutableListOf<String>()

    override suspend fun post(
        endpoint: String,
        query: Map<String, String>,
        body: String,
    ): HttpAnswer {
        endpoints += endpoint.substringAfterLast('/')
        queries += query
        bodies += body
        return answers.removeFirstOrNull() ?: throw IOException("synthetic")
    }
}

private class FakeAccount(
    var credentials: Credentials? = Credentials("synthetic-user", "synthetic-password"),
) : ShareAccount {
    var rejected = false

    override suspend fun usableCredentials() = credentials.takeUnless { rejected }

    override suspend fun markRejected(credentials: Credentials) {
        rejected = credentials == this.credentials
    }
}

private fun ok(body: String) = HttpAnswer(200, body)

private fun error(
    code: String,
    message: String = "synthetic",
) = HttpAnswer(500, """{"Code":"$code","Message":"$message"}""")

private val login = arrayOf(ok("\"$ACCOUNT\""), ok("\"$SESSION\""))

private fun reading(
    time: String = "Date($SAMPLE_MILLIS+0100)",
    value: String = "123",
    trend: String = "\"Flat\"",
) = """{"WT":"$time","ST":"$time","DT":"$time","Value":$value,"Trend":$trend}"""

/** Protected acceptance test: the Share adapter behind the source interface (AC-001, AC-038). */
class ShareAcceptanceTest {
    private suspend fun result(vararg answers: HttpAnswer) = ShareSource(ScriptedTransport(*answers), FakeAccount()).latest(WINDOW)

    private suspend fun failure(vararg answers: HttpAnswer) = assertIs<SourceResult.Failed>(result(*answers)).failure

    private suspend fun samples(body: String) = assertIs<SourceResult.Samples>(result(*login, ok(body))).samples

    @Test
    fun `Share and another source give the same reading with distinct origins`() =
        runTest {
            val time = Instant.ofEpochMilli(SAMPLE_MILLIS)
            val local =
                object : GlucoseSource {
                    override val id = SourceId("local")

                    override suspend fun latest(window: Duration) =
                        SourceResult.Samples(listOf(SourceSample(time, MilligramsPerDeciliter(123), Trend.FLAT)))
                }
            val share = ShareSource(ScriptedTransport(*login, ok("[${reading()}]")), FakeAccount())
            val (fromShare, fromLocal) =
                listOf(share, local).map { source ->
                    val samples = assertIs<SourceResult.Samples>(source.latest(WINDOW)).samples
                    Intake.of(source.id, samples, time).accepted.single()
                }
            assertEquals(fromLocal, fromShare.copy(source = fromLocal.source))
            assertEquals(SourceId("dexcom-share"), fromShare.source)
        }

    @Test
    fun `a sample without a usable time is kept without a time and does not hide the others`() =
        runTest {
            val body = "[${reading()},${reading(time = "")},${reading(time = "yesterday")}]"
            assertEquals(listOf(Instant.ofEpochMilli(SAMPLE_MILLIS), null, null), samples(body).map { it.sampleTime })
            val noTime = """[{"Value":100,"Trend":"Flat"}]"""
            assertEquals(null, samples(noTime).single().sampleTime)
        }

    @Test
    fun `each trend of Share is known and any other is unknown`() =
        runTest {
            val names =
                mapOf(
                    "DoubleUp" to Trend.DOUBLE_UP,
                    "SingleUp" to Trend.SINGLE_UP,
                    "FortyFiveUp" to Trend.FORTY_FIVE_UP,
                    "Flat" to Trend.FLAT,
                    "FortyFiveDown" to Trend.FORTY_FIVE_DOWN,
                    "SingleDown" to Trend.SINGLE_DOWN,
                    "DoubleDown" to Trend.DOUBLE_DOWN,
                    "NotComputable" to Trend.UNKNOWN,
                    "Sideways" to Trend.UNKNOWN,
                )
            assertEquals(names, names.mapValues { (name, _) -> samples("[${reading(trend = "\"$name\"")}]").single().trend })
        }

    @Test
    fun `an answer without readings is an answer`() = runTest { assertEquals(emptyList(), samples("[]")) }

    @Test
    fun `a session is reused and an expired one is renewed once`() =
        runTest {
            val transport =
                ScriptedTransport(*login, ok("[]"), ok("[]"), error("SessionNotValid"), ok("\"$SESSION\""), ok("[${reading()}]"))
            val source = ShareSource(transport, FakeAccount())
            repeat(2) { assertIs<SourceResult.Samples>(source.latest(WINDOW)) }
            assertEquals(1, assertIs<SourceResult.Samples>(source.latest(WINDOW)).samples.size)
            val read = "ReadPublisherLatestGlucoseValues"
            val renew = "LoginPublisherAccountById"
            assertEquals(
                listOf("AuthenticatePublisherAccount", renew, read, read, read, renew, read),
                transport.endpoints,
            )
        }

    @Test
    fun `a session that is refused right after its renewal does not loop`() =
        runTest {
            val transport = ScriptedTransport(*login, error("SessionNotValid"), ok("\"$SESSION\""), error("SessionNotValid"), ok("[]"))
            assertIs<SourceResult.Failed>(ShareSource(transport, FakeAccount()).latest(WINDOW))
            assertEquals(1, transport.answers.size)
        }

    @Test
    fun `a rejected login is never sent again`() =
        runTest {
            val rejections =
                listOf(
                    error("AccountPasswordInvalid"),
                    error("SSO_InternalError", "Cannot Authenticate by AccountName"),
                    error("SSO_AuthenticateMaxAttemptsExceeded"),
                    ok("\"$NOBODY\""),
                )
            for (rejection in rejections) {
                val transport = ScriptedTransport(rejection)
                val account = FakeAccount()
                val source = ShareSource(transport, account)
                repeat(2) { assertEquals(SourceResult.Failed(SourceFailure.LOGIN_FAILED), source.latest(WINDOW)) }
                assertEquals(1, transport.endpoints.size)
                assertEquals(true, account.rejected)
            }
        }

    @Test
    fun `failures have distinct causes and an unknown one stays unknown`() =
        runTest {
            assertEquals(SourceFailure.BUSY, failure(HttpAnswer(429, "")))
            assertEquals(SourceFailure.SOURCE_PROBLEM, failure(HttpAnswer(503, "<html>down</html>")))
            assertEquals(SourceFailure.SOURCE_PROBLEM, failure(*login, ok("<html>maintenance</html>")))
            assertEquals(SourceFailure.UNKNOWN, failure())
        }

    @Test
    fun `a login check names the result`() =
        runTest {
            suspend fun check(vararg answers: HttpAnswer) =
                ShareSource(ScriptedTransport(*answers), FakeAccount(null)).check(Credentials("a", "b"))
            assertEquals(LoginResult.ACCEPTED, check(*login))
            assertEquals(LoginResult.WRONG_LOGIN, check(error("AccountPasswordInvalid")))
            assertEquals(LoginResult.LOCKED, check(error("SSO_AuthenticateMaxAttemptsExceeded")))
            assertEquals(LoginResult.BUSY, check(HttpAnswer(429, "")))
            assertEquals(LoginResult.SHARE_PROBLEM, check(HttpAnswer(503, "")))
            assertEquals(LoginResult.UNREACHABLE, check())
        }

    @Test
    fun `the login and the password are only in the request body`() =
        runTest {
            val transport = ScriptedTransport(*login, ok("[]"))
            ShareSource(transport, FakeAccount()).latest(WINDOW)
            assertFalse(transport.queries.toString().contains("synthetic"))
            assertEquals(listOf(true, true, false), transport.bodies.map { it.contains("synthetic-password") })
            assertFalse(Credentials("synthetic-user", "synthetic-password").toString().contains("synthetic"))
        }
}
