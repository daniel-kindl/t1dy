package org.t1dy.prototype.update

import java.net.URI
import java.nio.file.Path
import java.security.PublicKey

enum class Rejection { BAD_SIGNATURE, BAD_MANIFEST, WRONG_PACKAGE, NOT_NEWER, INTEGRITY }

sealed interface Check {
    data class Available(val manifest: Manifest, val apkUrl: URI) : Check

    data class Rejected(val reason: Rejection, val detail: String) : Check
}

sealed interface Download {
    /** The verified APK. `resumedFrom` is the byte offset of the last request, 0 for a fresh download. */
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
    fun check(manifestUrl: URI, packageName: String, installedVersionCode: Long): Check = TODO()

    /** Downloads into `dir`, resuming a partial file, and verifies size and SHA-256. */
    fun download(available: Check.Available, dir: Path): Download = TODO()
}
