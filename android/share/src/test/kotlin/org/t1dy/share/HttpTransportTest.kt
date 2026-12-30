package org.t1dy.share

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.t1dy.core.SourceFailure
import org.t1dy.core.SourceResult
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.time.Duration
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

class HttpTransportTest {
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    private val requests = mutableListOf<String>()

    private fun transport(port: Int = server.address.port) = HttpTransport("http://127.0.0.1:$port/", HttpTransport.newThreads())

    private fun serve(
        status: Int,
        body: String,
        headers: Map<String, String> = emptyMap(),
    ) {
        server.createContext("/") { exchange ->
            requests += "${exchange.requestMethod} ${exchange.requestURI} ${exchange.requestBody.readBytes().decodeToString()}"
            headers.forEach(exchange.responseHeaders::add)
            exchange.sendResponseHeaders(status, body.length.toLong())
            exchange.responseBody.use { it.write(body.toByteArray()) }
        }
        server.start()
    }

    @AfterTest
    fun stop() = server.stop(0)

    @Test
    fun `a request has the query and the body`() =
        runBlocking {
            serve(200, "[]")
            val answer = transport().post("Read", mapOf("sessionId" to "a b", "minutes" to "5"), "{}")
            assertEquals(200 to "[]", answer.status to answer.body)
            assertTrue(Duration.between(answer.date, Instant.now()).abs() < Duration.ofMinutes(1))
            assertEquals(listOf("POST /Read?sessionId=a+b&minutes=5 {}"), requests)
        }

    @Test
    fun `an error status is an answer with its body`() =
        runBlocking {
            serve(500, "broken")
            val answer = transport().post("Read", emptyMap(), "{}")
            assertEquals(500 to "broken", answer.status to answer.body)
        }

    @Test
    fun `a redirect is not followed`() =
        runBlocking {
            serve(307, "", mapOf("Location" to "/elsewhere"))
            assertEquals(307, transport().post("Login", emptyMap(), "password").status)
            assertEquals(1, requests.size)
        }

    @Test
    fun `an error does not show the address`() =
        runBlocking {
            val closedPort = ServerSocket(0).use { it.localPort }
            val error =
                assertFailsWith<IOException> { transport(closedPort).post("Read", mapOf("sessionId" to "private"), "{}") }
            assertFalse(error.stackTraceToString().contains("private"))
        }

    @Test
    fun `a server that never answers does not hold the caller`() =
        runBlocking {
            ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { silent ->
                val time =
                    measureTime {
                        assertNull(withTimeoutOrNull(200.milliseconds) { transport(silent.localPort).post("Read", emptyMap(), "{}") })
                    }
                assertTrue(time < 5.seconds, "$time")
            }
        }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a rejection is stored also when the app is hidden before the answer`() =
        runTest {
            val answered = CompletableDeferred<Unit>()
            var rejected = false
            val account =
                object : ShareAccount {
                    override suspend fun usableCredentials() = Credentials("a", "b")

                    override suspend fun markRejected(credentials: Credentials) {
                        rejected = true
                    }
                }
            val transport =
                Transport { _, _, _ ->
                    answered.await()
                    HttpAnswer(500, """{"Code":"AccountPasswordInvalid"}""")
                }
            val source = ShareSource(transport, account)
            val fetch = launch { source.latest(Duration.ofHours(3)) }
            runCurrent()
            fetch.cancel()
            fetch.join()
            answered.complete(Unit)
            runCurrent()
            assertTrue(rejected)
        }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `one limit covers a whole fetch`() =
        runTest {
            val account =
                object : ShareAccount {
                    override suspend fun usableCredentials() = Credentials("a", "b")

                    override suspend fun markRejected(credentials: Credentials) = error("No answer says nothing about the login")
                }
            val source = ShareSource({ _, _, _ -> awaitCancellation() }, account)
            assertEquals(SourceResult.Failed(SourceFailure.UNKNOWN), source.latest(Duration.ofHours(3)))
            assertEquals(30_000, currentTime)
        }
}
