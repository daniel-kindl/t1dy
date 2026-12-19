package org.t1dy.prototype.update.tools

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Serves `<root>/<tag>/<asset>` like a GitHub Release: `/releases/download/<tag>/<asset>` answers
 * 302 to `/assets/<tag>/<asset>`, which serves the bytes with Range support, as the GitHub asset host
 * does. Faults for the checks: [cutOnce] drops the connection once per asset, keyed `<tag>/<asset>` or `<asset>`, after that many bytes;
 * [ignoreRange] answers every request with the whole file.
 */
class ReleaseServer(
    private val root: Path,
    port: Int = 0,
    cutOnce: Map<String, Long> = emptyMap(),
    private val ignoreRange: Boolean = false,
    private val log: (String) -> Unit = {},
) : AutoCloseable {
    /** One line per request: `GET <path> range=<header or ->`. */
    val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val pendingCuts = ConcurrentHashMap(cutOnce)
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0)

    init {
        server.createContext("/") { exchange -> exchange.use { handle(it) } }
        server.start()
    }

    val port: Int get() = server.address.port

    fun manifestUrl(tag: String): String = "http://127.0.0.1:$port/t1dy/t1dy/releases/download/$tag/manifest.json"

    private fun handle(exchange: HttpExchange) {
        val path = exchange.requestURI.path
        val range = exchange.requestHeaders.getFirst("Range")
        val line = "${exchange.requestMethod} $path range=${range ?: "-"}"
        requests += line
        log(line)
        val release = Regex("^/[^/]+/[^/]+/releases/download/([^/]+)/([^/]+)$").matchEntire(path)
        val asset = Regex("^/assets/([^/]+)/([^/]+)$").matchEntire(path)
        when {
            release != null -> {
                val (tag, name) = release.destructured
                exchange.responseHeaders.add("Location", "/assets/$tag/$name")
                exchange.sendResponseHeaders(FOUND, -1)
            }
            asset != null -> {
                val (tag, name) = asset.destructured
                serveFile(exchange, root.resolve(tag).resolve(name), tag, name, range)
            }
            else -> exchange.sendResponseHeaders(NOT_FOUND, -1)
        }
    }

    private fun serveFile(exchange: HttpExchange, file: Path, tag: String, name: String, range: String?) {
        // The real path, after symlinks, must stay inside the real release root.
        if (!Files.isRegularFile(file) || !file.toRealPath().startsWith(root.toRealPath())) {
            exchange.sendResponseHeaders(NOT_FOUND, -1)
            return
        }
        val size = Files.size(file)
        val start = range?.takeUnless { ignoreRange }?.let { Regex("^bytes=(\\d+)-$").matchEntire(it)?.groupValues?.get(1)?.toLong() } ?: 0L
        if (start > size) {
            exchange.responseHeaders.add("Content-Range", "bytes */$size")
            exchange.sendResponseHeaders(RANGE_NOT_SATISFIABLE, -1)
            return
        }
        exchange.responseHeaders.add("Accept-Ranges", "bytes")
        exchange.responseHeaders.add("Content-Type", "application/octet-stream")
        val length = size - start
        if (start > 0) {
            exchange.responseHeaders.add("Content-Range", "bytes $start-${size - 1}/$size")
            exchange.sendResponseHeaders(PARTIAL, length)
        } else {
            exchange.sendResponseHeaders(OK, length)
        }
        if (exchange.requestMethod == "HEAD") return
        val cut = pendingCuts.remove("$tag/$name") ?: pendingCuts.remove(name)
        Files.newInputStream(file).use { input ->
            input.skipNBytes(start)
            val out = exchange.responseBody
            if (cut != null) {
                out.write(input.readNBytes(cut.toInt()))
                out.flush()
                // Closing the socket without the rest of the declared length breaks the client's read.
                throw CutConnection()
            }
            input.transferTo(out)
        }
    }

    override fun close() = server.stop(0)

    /** Thrown mid-response: the server drops the exchange and the client sees a short body. */
    private class CutConnection : RuntimeException("cut")

    private companion object {
        const val OK = 200
        const val PARTIAL = 206
        const val FOUND = 302
        const val NOT_FOUND = 404
        const val RANGE_NOT_SATISFIABLE = 416
    }
}
