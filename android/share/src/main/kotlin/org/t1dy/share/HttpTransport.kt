package org.t1dy.share

import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Talks to the Share server outside the US.
 *
 * A DNS lookup and a connection try cannot be interrupted, so each request has its own thread.
 * A cancelled request returns at once and leaves its thread to end alone. The URL has the
 * session ID, so no error passes it on.
 */
public class HttpTransport internal constructor(
    private val baseUrl: String,
    private val threads: ExecutorService,
) : Transport {
    public constructor() : this(OUTSIDE_US, newThreads())

    override suspend fun post(
        endpoint: String,
        query: Map<String, String>,
        body: String,
    ): HttpAnswer =
        suspendCancellableCoroutine { continuation ->
            val exchange = Exchange(address(endpoint, query), body)
            // Closing a connection can block too.
            continuation.invokeOnCancellation { threads.execute(exchange::stop) }
            threads.execute {
                val result = runCatching { exchange.run() }
                result.fold(
                    onSuccess = { continuation.resume(it) },
                    onFailure = { continuation.resumeWithException(IOException("No answer: ${it.javaClass.simpleName}")) },
                )
            }
        }

    private fun address(
        endpoint: String,
        query: Map<String, String>,
    ): String {
        val parameters = query.map { (name, value) -> "$name=${URLEncoder.encode(value, Charsets.UTF_8)}" }
        return baseUrl + endpoint + if (query.isEmpty()) "" else parameters.joinToString("&", prefix = "?")
    }

    private class Exchange(
        private val address: String,
        private val body: String,
    ) {
        @Volatile private var connection: HttpURLConnection? = null

        @Volatile private var stopped = false

        fun stop() {
            stopped = true
            connection?.disconnect()
        }

        fun run(): HttpAnswer {
            val open = URI(address).toURL().openConnection() as HttpURLConnection
            connection = open
            try {
                if (stopped) throw IOException("stopped")
                open.requestMethod = "POST"
                open.connectTimeout = TIMEOUT_MILLIS
                open.readTimeout = TIMEOUT_MILLIS
                // A redirect would send the password to another address.
                open.instanceFollowRedirects = false
                open.useCaches = false
                open.doOutput = true
                open.setRequestProperty("Content-Type", "application/json")
                open.setRequestProperty("Accept", "application/json")
                open.outputStream.use { it.write(body.toByteArray()) }
                val status = open.responseCode
                val stream = if (status < FIRST_ERROR) open.inputStream else open.errorStream
                val content = stream?.use { it.readNBytes(MAX_ANSWER_BYTES) } ?: ByteArray(0)
                val date = open.date.takeIf { it > 0 }?.let(Instant::ofEpochMilli)
                return HttpAnswer(status, content.decodeToString(), date)
            } finally {
                open.disconnect()
            }
        }
    }

    internal companion object {
        const val OUTSIDE_US = "https://shareous1.dexcom.com/ShareWebServices/Services/"
        private const val TIMEOUT_MILLIS = 15_000
        private const val FIRST_ERROR = 400

        /** 3 hours of readings need about 5 kB. */
        private const val MAX_ANSWER_BYTES = 1_000_000

        fun newThreads(): ExecutorService = Executors.newCachedThreadPool { work -> Thread(work, "share").apply { isDaemon = true } }
    }
}
