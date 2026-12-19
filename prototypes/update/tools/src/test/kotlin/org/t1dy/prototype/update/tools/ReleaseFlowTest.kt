package org.t1dy.prototype.update.tools

import org.junit.jupiter.api.io.TempDir
import org.t1dy.prototype.update.Check
import org.t1dy.prototype.update.Download
import org.t1dy.prototype.update.Rejection
import org.t1dy.prototype.update.Signatures
import org.t1dy.prototype.update.UpdateClient
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The phone checks of P4 that need no device: AC-049 tamper, signature and resume, against a fake GitHub Release. */
class ReleaseFlowTest {
    @TempDir
    lateinit var temp: Path

    private val keys = Signatures.generate()
    private val packageName = "org.t1dy.prototype.update"

    private fun publish(size: Int = 300_000): Path {
        val root = Files.createDirectories(temp.resolve("releases"))
        val apk = temp.resolve("update-2.apk")
        Files.write(apk, Random(7).nextBytes(size))
        Release.publish(root, "v2", apk, keys.private, packageName, 2, "0.0.2", "cd".repeat(32))
        return root
    }

    private fun client() = UpdateClient(keys.public)

    private fun available(server: ReleaseServer): Check.Available =
        assertIs<Check.Available>(client().check(URI(server.manifestUrl("v2")), packageName, installedVersionCode = 1))

    private fun apkRequests(server: ReleaseServer) = server.requests.filter { "update-2.apk" in it }

    @Test
    fun `a valid release downloads through the redirect and verifies`() {
        val root = publish()
        ReleaseServer(root).use { server ->
            val done = assertIs<Download.Complete>(client().download(available(server), temp.resolve("dl")))
            assertEquals(0, done.resumedFrom)
            assertEquals(Release.sha256(root.resolve("v2/update-2.apk")), Release.sha256(done.apk))
            assertTrue(server.requests.any { it.startsWith("GET /t1dy/t1dy/releases/download/v2/update-2.apk") })
            assertTrue(server.requests.any { it.startsWith("GET /assets/v2/update-2.apk") })
        }
    }

    @Test
    fun `a manifest with a bad signature is rejected before any package byte is fetched`() {
        val root = publish()
        val manifest = root.resolve("v2/manifest.json")
        Files.writeString(manifest, Files.readString(manifest).replace("\"versionCode\":2", "\"versionCode\":9"))
        ReleaseServer(root).use { server ->
            val result = client().check(URI(server.manifestUrl("v2")), packageName, installedVersionCode = 1)
            assertEquals(Rejection.BAD_SIGNATURE, assertIs<Check.Rejected>(result).reason)
            assertEquals(emptyList(), apkRequests(server))
        }
    }

    @Test
    fun `a manifest signed by another key is rejected`() {
        val root = publish()
        val other = Signatures.generate()
        val bytes = Files.readAllBytes(root.resolve("v2/manifest.json"))
        Files.writeString(root.resolve("v2/manifest.json.sig"), java.util.Base64.getEncoder().encodeToString(Signatures.sign(other.private, bytes)))
        ReleaseServer(root).use { server ->
            val result = client().check(URI(server.manifestUrl("v2")), packageName, installedVersionCode = 1)
            assertEquals(Rejection.BAD_SIGNATURE, assertIs<Check.Rejected>(result).reason)
        }
    }

    @Test
    fun `a missing signature is rejected`() {
        val root = publish()
        Files.delete(root.resolve("v2/manifest.json.sig"))
        ReleaseServer(root).use { server ->
            val result = client().check(URI(server.manifestUrl("v2")), packageName, installedVersionCode = 1)
            assertEquals(Rejection.BAD_SIGNATURE, assertIs<Check.Rejected>(result).reason)
        }
    }

    @Test
    fun `a tampered package is rejected and deleted`() {
        val root = publish()
        val asset = root.resolve("v2/update-2.apk")
        val bytes = Files.readAllBytes(asset)
        bytes[bytes.size / 2] = (bytes[bytes.size / 2] + 1).toByte()
        Files.write(asset, bytes)
        ReleaseServer(root).use { server ->
            val dir = temp.resolve("dl")
            val result = client().download(available(server), dir)
            assertEquals(Rejection.INTEGRITY, assertIs<Download.Rejected>(result).reason)
            assertEquals(emptyList(), dir.listDirectoryEntries())
        }
    }

    @Test
    fun `a package longer than the manifest size is rejected`() {
        val root = publish()
        Files.write(root.resolve("v2/update-2.apk"), byteArrayOf(0), java.nio.file.StandardOpenOption.APPEND)
        ReleaseServer(root).use { server ->
            val dir = temp.resolve("dl")
            assertEquals(Rejection.INTEGRITY, assertIs<Download.Rejected>(client().download(available(server), dir)).reason)
            assertEquals(emptyList(), dir.listDirectoryEntries())
        }
    }

    @Test
    fun `an interrupted download resumes from the bytes on disk`() {
        val root = publish()
        val cut = 100_000L
        ReleaseServer(root, cutOnce = mapOf("update-2.apk" to cut)).use { server ->
            val dir = temp.resolve("dl")
            val target = available(server)
            val first = assertIs<Download.Interrupted>(client().download(target, dir))
            assertEquals(cut, first.bytesOnDisk)
            val done = assertIs<Download.Complete>(client().download(target, dir))
            assertEquals(cut, done.resumedFrom)
            assertEquals(Release.sha256(root.resolve("v2/update-2.apk")), Release.sha256(done.apk))
            assertTrue(apkRequests(server).any { it.endsWith("range=bytes=$cut-") && it.startsWith("GET /assets/") })
        }
    }

    @Test
    fun `a server that ignores the range restarts the download from zero`() {
        val root = publish()
        val dir = Files.createDirectories(temp.resolve("dl"))
        ReleaseServer(root, cutOnce = mapOf("update-2.apk" to 50_000L), ignoreRange = true).use { server ->
            val target = available(server)
            assertIs<Download.Interrupted>(client().download(target, dir))
            val done = assertIs<Download.Complete>(client().download(target, dir))
            assertEquals(0, done.resumedFrom)
            assertEquals(Release.sha256(root.resolve("v2/update-2.apk")), Release.sha256(done.apk))
        }
    }

    @Test
    fun `a release that is not newer is rejected`() {
        ReleaseServer(publish()).use { server ->
            val result = client().check(URI(server.manifestUrl("v2")), packageName, installedVersionCode = 2)
            assertEquals(Rejection.NOT_NEWER, assertIs<Check.Rejected>(result).reason)
        }
    }

    @Test
    fun `a release for another package is rejected`() {
        ReleaseServer(publish()).use { server ->
            val result = client().check(URI(server.manifestUrl("v2")), "org.example.other", installedVersionCode = 1)
            assertEquals(Rejection.WRONG_PACKAGE, assertIs<Check.Rejected>(result).reason)
        }
    }
}
