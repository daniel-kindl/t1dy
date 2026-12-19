package org.t1dy.prototype.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ManifestTest {
    private val manifest = Manifest("org.t1dy.prototype.update", 2, "0.0.2", "update-2.apk", 1234, "ab".repeat(32), "cd".repeat(32))

    @Test
    fun `a manifest survives its JSON form`() {
        assertEquals(manifest, Manifest.parse(manifest.toJson()))
    }

    @Test
    fun `a manifest with a missing field is invalid`() {
        assertFailsWith<IllegalArgumentException> { Manifest.parse("""{"packageName":"x"}""".toByteArray()) }
    }

    @Test
    fun `an asset name with a path is invalid`() {
        val json = String(manifest.copy(apk = "../other.apk").toJson())
        assertFailsWith<IllegalArgumentException> { Manifest.parse(json.toByteArray()) }
    }

    @Test
    fun `a hash that is not 64 hex digits is invalid`() {
        assertFailsWith<IllegalArgumentException> { Manifest.parse(manifest.copy(sha256 = "xyz").toJson()) }
    }

    @Test
    fun `a signature verifies only the exact signed bytes`() {
        val keys = Signatures.generate()
        val bytes = manifest.toJson()
        val signature = Signatures.sign(keys.private, bytes)
        assertTrue(Signatures.verify(keys.public, bytes, signature))
        assertFalse(Signatures.verify(keys.public, manifest.copy(versionCode = 3).toJson(), signature))
        assertFalse(Signatures.verify(Signatures.generate().public, bytes, signature))
        assertFalse(Signatures.verify(keys.public, bytes, byteArrayOf(1, 2, 3)))
    }
}
