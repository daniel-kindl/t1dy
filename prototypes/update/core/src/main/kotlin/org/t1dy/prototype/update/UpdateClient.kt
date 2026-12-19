package org.t1dy.prototype.update

import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.security.PublicKey
import java.util.Base64
import java.util.HexFormat

enum class Rejection { BAD_SIGNATURE, BAD_MANIFEST, WRONG_PACKAGE, NOT_NEWER, INTEGRITY }

sealed interface Check {
    data class Available(val manifest: Manifest, val apkUrl: URI) : Check

    data class Rejected(val reason: Rejection, val detail: String) : Check
}

sealed interface Download {
    /** The verified APK. `resumedFrom` is the byte offset it resumed from, 0 for a fresh download. */
    data class Complete(val apk: Path, val resumedFrom: Long) : Download

    /** The transfer broke; the partial file stays, and the next [UpdateClient.download] resumes it. */
    data class Interrupted(val bytesOnDisk: Long, val cause: String) : Download

    /** The file did not match the manifest and was deleted. */
    data class Rejected(val reason: Rejection, val detail: String) : Download
}

/**
 * Checks a release like a GitHub Release: `<manifestUrl>` and `<manifestUrl>.sig`, then the APK asset
 * next to it. Nothing is trusted before the manifest signature verifies.
 */
class UpdateClient(private val publicKey: PublicKey, private val http: Http = Http()) {
    /** Network failures throw [IOException]; a release that must not be installed is [Check.Rejected]. */
    fun check(manifestUrl: URI, packageName: String, installedVersionCode: Long): Check {
        val bytes = http.bytes(manifestUrl, MAX_MANIFEST_BYTES)
        val signature = try {
            Base64.getDecoder().decode(String(http.bytes(URI("$manifestUrl.sig"), MAX_SIGNATURE_BYTES), Charsets.US_ASCII).trim())
        } catch (missing: Http.Status) {
            return Check.Rejected(Rejection.BAD_SIGNATURE, "no signature: ${missing.message}")
        } catch (invalid: IllegalArgumentException) {
            return Check.Rejected(Rejection.BAD_SIGNATURE, "signature is not Base64: ${invalid.message}")
        }
        if (!Signatures.verify(publicKey, bytes, signature)) {
            return Check.Rejected(Rejection.BAD_SIGNATURE, "manifest signature does not verify")
        }
        val manifest = try {
            Manifest.parse(bytes)
        } catch (invalid: IllegalArgumentException) {
            return Check.Rejected(Rejection.BAD_MANIFEST, invalid.message ?: "invalid manifest")
        }
        if (manifest.packageName != packageName) {
            return Check.Rejected(Rejection.WRONG_PACKAGE, "manifest is for ${manifest.packageName}")
        }
        if (manifest.versionCode <= installedVersionCode) {
            return Check.Rejected(Rejection.NOT_NEWER, "release ${manifest.versionCode}, installed $installedVersionCode")
        }
        return Check.Available(manifest, manifestUrl.resolve(manifest.apk))
    }

    /** Downloads into `dir`, resuming a partial file, and verifies size and SHA-256. */
    fun download(available: Check.Available, dir: Path): Download {
        val manifest = available.manifest
        Files.createDirectories(dir)
        val part = dir.resolve("${manifest.apk}.part")
        val target = dir.resolve(manifest.apk)
        Files.deleteIfExists(target)
        var offset = if (Files.exists(part)) Files.size(part) else 0L
        if (offset > manifest.size) {
            Files.delete(part)
            offset = 0
        }
        if (offset == manifest.size) return verify(part, target, manifest, resumedFrom = offset)
        val resumedFrom: Long
        try {
            val response = http.get(available.apkUrl, rangeFrom = offset)
            try {
                resumedFrom = if (offset > 0 && response.status == PARTIAL && contentRangeStart(response) == offset) offset else 0L
                val options = if (resumedFrom > 0) {
                    arrayOf(StandardOpenOption.CREATE, StandardOpenOption.APPEND)
                } else {
                    arrayOf(StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)
                }
                response.connection.inputStream.use { input ->
                    Files.newOutputStream(part, *options).use { output ->
                        val buffer = ByteArray(BUFFER)
                        var written = resumedFrom
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            written += read
                            if (written > manifest.size) {
                                Files.delete(part)
                                return Download.Rejected(Rejection.INTEGRITY, "more than the manifest size ${manifest.size}")
                            }
                            output.write(buffer, 0, read)
                        }
                    }
                }
            } finally {
                response.connection.disconnect()
            }
        } catch (broken: IOException) {
            return Download.Interrupted(if (Files.exists(part)) Files.size(part) else 0L, broken.toString())
        }
        val size = Files.size(part)
        if (size < manifest.size) return Download.Interrupted(size, "short body: $size of ${manifest.size} bytes")
        return verify(part, target, manifest, resumedFrom)
    }

    private fun verify(part: Path, target: Path, manifest: Manifest, resumedFrom: Long): Download {
        val hash = sha256(part)
        if (hash != manifest.sha256) {
            Files.delete(part)
            return Download.Rejected(Rejection.INTEGRITY, "SHA-256 $hash, manifest ${manifest.sha256}")
        }
        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING)
        return Download.Complete(target, resumedFrom)
    }

    private fun contentRangeStart(response: Http.Response): Long? =
        response.connection.getHeaderField("Content-Range")
            ?.let { Regex("^bytes (\\d+)-\\d+/\\d+$").matchEntire(it.trim()) }
            ?.groupValues?.get(1)?.toLongOrNull()

    companion object {
        private const val MAX_MANIFEST_BYTES = 16 * 1024
        private const val MAX_SIGNATURE_BYTES = 1024
        private const val PARTIAL = 206
        private const val BUFFER = 64 * 1024

        fun sha256(file: Path): String {
            val digest = MessageDigest.getInstance("SHA-256")
            Files.newInputStream(file).use { input ->
                val buffer = ByteArray(BUFFER)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return HexFormat.of().formatHex(digest.digest())
        }
    }
}
