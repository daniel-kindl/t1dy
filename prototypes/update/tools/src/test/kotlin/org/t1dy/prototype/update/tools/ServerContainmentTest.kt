package org.t1dy.prototype.update.tools

import org.junit.jupiter.api.io.TempDir
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

/** The release server serves only files whose real path is inside the release root. */
class ServerContainmentTest {
    @TempDir
    lateinit var temp: Path

    private fun status(server: ReleaseServer, path: String): Int {
        val connection = URI("http://127.0.0.1:${server.port}$path").toURL().openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = false
        return connection.responseCode.also { connection.disconnect() }
    }

    @Test
    fun `a symlink that leaves the release root is not served`() {
        val root = Files.createDirectories(temp.resolve("releases/v1"))
        Files.writeString(temp.resolve("secret.txt"), "outside")
        Files.createSymbolicLink(root.resolve("secret.apk"), temp.resolve("secret.txt"))
        Files.writeString(root.resolve("inside.apk"), "inside")
        ReleaseServer(temp.resolve("releases")).use { server ->
            assertEquals(200, status(server, "/assets/v1/inside.apk"))
            assertEquals(404, status(server, "/assets/v1/secret.apk"))
        }
    }

    @Test
    fun `a symlinked tag folder that leaves the release root is not served`() {
        Files.createDirectories(temp.resolve("releases"))
        val outside = Files.createDirectories(temp.resolve("outside"))
        Files.writeString(outside.resolve("a.apk"), "outside")
        Files.createSymbolicLink(temp.resolve("releases/v2"), outside)
        ReleaseServer(temp.resolve("releases")).use { server ->
            assertEquals(404, status(server, "/assets/v2/a.apk"))
        }
    }
}
