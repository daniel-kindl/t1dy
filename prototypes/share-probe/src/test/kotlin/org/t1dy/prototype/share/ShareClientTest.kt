package org.t1dy.prototype.share

import java.io.IOException
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val ACCOUNT = "11111111-2222-3333-4444-555555555555"
private const val SESSION = "66666666-7777-8888-9999-000000000000"

/** Answers each request with the next scripted response and records it. */
private class ScriptedTransport(vararg responses: HttpResponse) : Transport {
    val calls = mutableListOf<Triple<String, Map<String, String>, String>>()
    val answers = ArrayDeque(responses.toList())

    override fun post(endpoint: String, query: Map<String, String>, body: String): HttpResponse {
        calls += Triple(endpoint, query, body)
        return answers.removeFirst()
    }
}

private fun ok(body: String) = HttpResponse(200, body)
private fun error(code: String, message: String = "synthetic") = HttpResponse(500, """{"Code":"$code","Message":"$message"}""")
private val credentials = Credentials("synthetic-user", "synthetic-password")
private val loggedIn = arrayOf(ok("\"$ACCOUNT\""), ok("\"$SESSION\""))

private fun kindOf(vararg responses: HttpResponse, action: (ShareClient) -> Unit): FailureKind {
    val client = ShareClient(ScriptedTransport(*responses), credentials)
    return assertFailsWith<ShareException> { action(client) }.kind
}

class ShareClientTest {
    @Test
    fun `login uses the publisher account in two steps`() {
        val transport = ScriptedTransport(*loggedIn)
        ShareClient(transport, credentials).login()
        assertEquals(listOf(ShareClient.AUTHENTICATE, ShareClient.LOGIN), transport.calls.map { it.first })
        val authenticate = Json.parseToJsonElement(transport.calls[0].third).jsonObject
        assertEquals("synthetic-user", authenticate.getValue("accountName").jsonPrimitive.content)
        assertEquals(ShareClient.APPLICATION_ID, authenticate.getValue("applicationId").jsonPrimitive.content)
        val login = Json.parseToJsonElement(transport.calls[1].third).jsonObject
        assertEquals(ACCOUNT, login.getValue("accountId").jsonPrimitive.content)
    }

    @Test
    fun `a renewal reuses the account ID`() {
        val transport = ScriptedTransport(*loggedIn, ok("\"$SESSION\""))
        val client = ShareClient(transport, credentials)
        client.login()
        client.login()
        assertEquals(listOf(ShareClient.AUTHENTICATE, ShareClient.LOGIN, ShareClient.LOGIN), transport.calls.map { it.first })
    }

    @Test
    fun `latest reading returns the sample time and sends the session`() {
        val transport = ScriptedTransport(
            *loggedIn,
            ok("""[{"WT":"Date(1767571500000)","ST":"Date(1767571500000)","DT":"Date(1767571500000+0100)","Value":123,"Trend":"Flat"}]"""),
        )
        val client = ShareClient(transport, credentials)
        client.login()
        assertEquals(listOf(Instant.ofEpochMilli(1767571500000)), client.readings(10, 1))
        assertEquals(mapOf("sessionId" to SESSION, "minutes" to "10", "maxCount" to "1"), transport.calls.last().second)
    }

    @Test
    fun `backfill of 24 hours fits one request and keeps the order`() {
        val day = (0 until 288).joinToString(",", "[", "]") { """{"DT":"Date(${1767571500000 - it * 300_000L}-0500)","Value":1}""" }
        val client = ShareClient(ScriptedTransport(*loggedIn, ok(day)), credentials)
        client.login()
        val samples = client.readings(ShareClient.MAX_MINUTES, ShareClient.MAX_COUNT)
        assertEquals(288, samples.size)
        assertEquals(samples.sortedDescending(), samples)
    }

    @Test
    fun `an empty answer is no reading`() {
        val client = ShareClient(ScriptedTransport(*loggedIn, ok("[]")), credentials)
        client.login()
        assertEquals(emptyList(), client.readings(10, 1))
    }

    @Test
    fun `an expired session is recognized`() {
        assertEquals(FailureKind.SESSION_EXPIRED, kindOf(*loggedIn, error("SessionNotValid")) { it.login(); it.readings(10, 1) })
        assertEquals(FailureKind.SESSION_EXPIRED, kindOf(*loggedIn, error("SessionIdNotFound")) { it.login(); it.readings(10, 1) })
        assertEquals(FailureKind.SESSION_EXPIRED, kindOf { it.readings(10, 1) })
    }

    @Test
    fun `authentication failures are recognized`() {
        assertEquals(FailureKind.AUTH_FAILED, kindOf(error("AccountPasswordInvalid")) { it.login() })
        assertEquals(FailureKind.AUTH_FAILED, kindOf(error("SSO_InternalError", "Cannot Authenticate by AccountName")) { it.login() })
        assertEquals(FailureKind.AUTH_FAILED, kindOf(ok("\"00000000-0000-0000-0000-000000000000\"")) { it.login() })
        assertEquals(FailureKind.MAX_ATTEMPTS, kindOf(error("SSO_AuthenticateMaxAttemptsExceeded")) { it.login() })
    }

    @Test
    fun `rate limits, server errors and network failures are recognized`() {
        val limited = assertFailsWith<ShareException> {
            ShareClient(ScriptedTransport(HttpResponse(429, "")), credentials).login()
        }
        assertEquals(FailureKind.RATE_LIMITED, limited.kind)
        assertEquals(429, limited.status)
        val server = assertFailsWith<ShareException> {
            ShareClient(ScriptedTransport(error("SomethingNew")), credentials).login()
        }
        assertEquals(FailureKind.SERVER to "other", server.kind to server.code)
        assertEquals(FailureKind.SERVER, kindOf(HttpResponse(503, "<html>down</html>")) { it.login() })
        val offline = ShareClient({ _, _, _ -> throw IOException("synthetic") }, credentials)
        assertEquals(FailureKind.NETWORK, assertFailsWith<ShareException> { offline.login() }.kind)
    }

    @Test
    fun `malformed answers are recognized`() {
        assertEquals(FailureKind.MALFORMED, kindOf(ok("not json")) { it.login() })
        assertEquals(FailureKind.MALFORMED, kindOf(ok("\"not-an-id\"")) { it.login() })
        assertEquals(FailureKind.MALFORMED, kindOf(*loggedIn, ok("""[{"DT":"yesterday"}]""")) { it.login(); it.readings(10, 1) })
        assertEquals(FailureKind.MALFORMED, kindOf(*loggedIn, ok("""{"DT":"Date(1)"}""")) { it.login(); it.readings(10, 1) })
    }

    @Test
    fun `requests outside the Share limits are refused before sending`() {
        val transport = ScriptedTransport(*loggedIn)
        val client = ShareClient(transport, credentials)
        client.login()
        assertFailsWith<IllegalArgumentException> { client.readings(ShareClient.MAX_MINUTES + 1, 1) }
        assertFailsWith<IllegalArgumentException> { client.readings(10, ShareClient.MAX_COUNT + 1) }
        assertEquals(2, transport.calls.size)
    }

    @Test
    fun `errors and credentials never show a secret`() {
        val failure = assertFailsWith<ShareException> {
            ShareClient(ScriptedTransport(error("AccountPasswordInvalid", "synthetic-user synthetic-password")), credentials).login()
        }
        val text = "${failure.message} $credentials"
        listOf("synthetic-user", "synthetic-password", ACCOUNT, SESSION).forEach { assertFalse(it in text, it) }
    }

    @Test
    fun `an account code wins over the rate-limit status`() {
        val locked = HttpResponse(429, """{"Code":"SSO_AuthenticateMaxAttemptsExceeded","Message":"synthetic"}""")
        assertEquals(FailureKind.MAX_ATTEMPTS, kindOf(locked) { it.login() })
        val wrong = HttpResponse(429, """{"Code":"AccountPasswordInvalid","Message":"synthetic"}""")
        assertEquals(FailureKind.AUTH_FAILED, kindOf(wrong) { it.login() })
    }

    @Test
    fun `an unknown error code is not kept`() {
        val failure = assertFailsWith<ShareException> {
            ShareClient(ScriptedTransport(error("synthetic-user:$ACCOUNT")), credentials).login()
        }
        assertEquals("other", failure.code)
        listOf("synthetic-user", ACCOUNT).forEach { assertFalse(it in failure.message.orEmpty(), it) }
    }

    @Test
    fun `a 429 with a session code is a rate limit, not an expired session`() {
        listOf("SessionNotValid", "SessionIdNotFound").forEach { code ->
            val limited = HttpResponse(429, """{"Code":"$code","Message":"synthetic"}""")
            assertEquals(FailureKind.RATE_LIMITED, kindOf(*loggedIn, limited) { it.login(); it.readings(10, 1) }, code)
        }
    }
}
