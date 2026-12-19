package org.t1dy.prototype.update

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** Plain HttpURLConnection GETs with manual redirects, so a Range header survives the redirect. */
class Http(private val connectTimeoutMs: Int = 10_000, private val readTimeoutMs: Int = 20_000) {
    /** An open response with a 2xx status. The caller reads and disconnects it. */
    class Response(val connection: HttpURLConnection, val status: Int)

    /** Status codes the caller handles itself, for example 404 or 416. */
    class Status(val code: Int, url: URI) : IOException("HTTP $code for $url")

    fun get(url: URI, rangeFrom: Long = 0): Response =
        try {
            follow(url, rangeFrom)
        } catch (malformed: IllegalArgumentException) {
            // A malformed Location or URL from the server is a failed request, not a crash.
            throw IOException("malformed URL: ${malformed.message}", malformed)
        }

    private fun follow(url: URI, rangeFrom: Long): Response {
        var current = url
        repeat(MAX_REDIRECTS + 1) {
            if (current.scheme != "https" && current.scheme != "http") throw IOException("unsupported scheme ${current.scheme}")
            val connection = current.toURL().openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            // A compressed body would break byte offsets for resume.
            connection.setRequestProperty("Accept-Encoding", "identity")
            if (rangeFrom > 0) connection.setRequestProperty("Range", "bytes=$rangeFrom-")
            val status = connection.responseCode
            when (status) {
                in 200..299 -> return Response(connection, status)
                301, 302, 303, 307, 308 -> {
                    val location = connection.getHeaderField("Location") ?: throw IOException("redirect without Location")
                    connection.disconnect()
                    val next = current.resolve(location)
                    // A redirect may not downgrade from https to http.
                    if (current.scheme == "https" && next.scheme != "https") throw IOException("redirect to ${next.scheme}")
                    current = next
                }
                else -> {
                    connection.disconnect()
                    throw Status(status, current)
                }
            }
        }
        throw IOException("more than $MAX_REDIRECTS redirects")
    }

    fun bytes(url: URI, limit: Int): ByteArray {
        val response = get(url)
        try {
            response.connection.inputStream.use { input ->
                val bytes = input.readNBytes(limit + 1)
                if (bytes.size > limit) throw IOException("response over $limit bytes")
                return bytes
            }
        } finally {
            response.connection.disconnect()
        }
    }

    private companion object {
        const val MAX_REDIRECTS = 5
    }
}
