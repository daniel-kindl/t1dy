package org.t1dy.prototype.background

import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException

/** One fetch. It returns a failure kind, or "ok", and never a reading. */
fun interface Source {
    fun fetch(): String

    companion object {
        const val LOCAL = "local"
        const val HTTP = "http"

        /** A content-free endpoint: the fake source still crosses the network, like Share would. */
        const val DEFAULT_URL = "https://www.gstatic.com/generate_204"

        fun of(config: RunConfig): Source = when (config.source) {
            LOCAL -> Source { "ok" }
            HTTP -> HttpSource(config.url)
            else -> Source { "unknown_source" }
        }
    }
}

private const val TIMEOUT_MS = 20_000

private class HttpSource(private val url: String) : Source {
    override fun fetch(): String {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.useCaches = false
        return try {
            val status = connection.responseCode
            if (status in 200..299) "ok" else "http_$status"
        } catch (_: SocketTimeoutException) {
            "timeout"
        } catch (_: UnknownHostException) {
            "dns"
        } catch (_: IOException) {
            "network"
        } finally {
            connection.disconnect()
        }
    }
}
