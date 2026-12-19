package org.t1dy.prototype.update.tools

import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.io.TempDir
import org.t1dy.prototype.update.Check
import org.t1dy.prototype.update.Download
import org.t1dy.prototype.update.Manifest
import org.t1dy.prototype.update.Signatures
import org.t1dy.prototype.update.UpdateClient
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** A broken or hostile server fails an update cleanly with an I/O error or a rejection, never a crash. */
class HostileServerTest {
    @TempDir
    lateinit var temp: Path

    private val keys = Signatures.generate()

    private fun serve(handler: (com.sun.net.httpserver.HttpExchange) -> Unit): HttpServer =
        HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            createContext("/") { exchange -> exchange.use(handler) }
            start()
        }

    private fun HttpServer.url(path: String) = URI("http://127.0.0.1:${address.port}$path")

    @Test
    fun `a malformed redirect is an IO error`() {
        val server = serve { exchange ->
            exchange.responseHeaders.add("Location", "http://[bad")
            exchange.sendResponseHeaders(302, -1)
        }
        try {
            assertFailsWith<IOException> { UpdateClient(keys.public).check(server.url("/manifest.json"), "p", 1) }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `a redirect to another scheme is an IO error`() {
        val server = serve { exchange ->
            exchange.responseHeaders.add("Location", "file:///etc/passwd")
            exchange.sendResponseHeaders(302, -1)
        }
        try {
            assertFailsWith<IOException> { UpdateClient(keys.public).check(server.url("/manifest.json"), "p", 1) }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `an overflowing content range does not crash the download`() {
        val body = ByteArray(1000) { it.toByte() }
        val server = serve { exchange ->
            exchange.responseHeaders.add("Content-Range", "bytes 99999999999999999999-99999999999999999999/1000")
            exchange.sendResponseHeaders(206, body.size.toLong())
            exchange.responseBody.write(body)
        }
        try {
            val dir = Files.createDirectories(temp.resolve("dl"))
            Files.write(dir.resolve("a.apk.part"), ByteArray(10))
            val manifest = Manifest("p", 2, "2", "a.apk", 1000, UpdateClient.sha256(temp.resolve("dl/a.apk.part")), "cd".repeat(32))
            val result = UpdateClient(keys.public).download(Check.Available(manifest, server.url("/a.apk")), dir)
            assertIs<Download.Rejected>(result)
        } finally {
            server.stop(0)
        }
    }
}
