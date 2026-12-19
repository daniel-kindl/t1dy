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
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** A partial file that is already complete is verified locally, not requested again (a 416 loop). */
class ResumeEdgeTest {
    @TempDir
    lateinit var temp: Path

    private val keys = Signatures.generate()
    private val packageName = "org.t1dy.prototype.update"

    private fun setUp(): Pair<Path, Path> {
        val root = Files.createDirectories(temp.resolve("releases"))
        val apk = temp.resolve("update-2.apk")
        Files.write(apk, Random(3).nextBytes(200_000))
        Release.publish(root, "v2", apk, keys.private, packageName, 2, "0.0.2", "cd".repeat(32))
        return root to Files.createDirectories(temp.resolve("dl"))
    }

    private fun available(server: ReleaseServer) =
        assertIs<Check.Available>(UpdateClient(keys.public).check(URI(server.manifestUrl("v2")), packageName, 1))

    @Test
    fun `a complete partial file is verified without another request`() {
        val (root, dir) = setUp()
        Files.copy(root.resolve("v2/update-2.apk"), dir.resolve("update-2.apk.part"))
        ReleaseServer(root).use { server ->
            val done = assertIs<Download.Complete>(UpdateClient(keys.public).download(available(server), dir))
            assertEquals(200_000, done.resumedFrom)
            assertEquals(emptyList(), server.requests.filter { "update-2.apk" in it })
        }
    }

    @Test
    fun `a complete partial file with wrong bytes is rejected and removed`() {
        val (root, dir) = setUp()
        Files.write(dir.resolve("update-2.apk.part"), Random(4).nextBytes(200_000))
        ReleaseServer(root).use { server ->
            val result = UpdateClient(keys.public).download(available(server), dir)
            assertEquals(Rejection.INTEGRITY, assertIs<Download.Rejected>(result).reason)
            assertEquals(false, Files.exists(dir.resolve("update-2.apk.part")))
        }
    }
}
