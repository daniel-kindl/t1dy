package org.t1dy.prototype.update

/**
 * The signed description of one release. `apk` is the asset name, resolved against the manifest URL,
 * as GitHub resolves the assets of one release tag. `certSha256` is the SHA-256 of the APK signing
 * certificate, lowercase hex.
 */
data class Manifest(
    val packageName: String,
    val versionCode: Long,
    val versionName: String,
    val apk: String,
    val size: Long,
    val sha256: String,
    val certSha256: String,
) {
    fun toJson(): ByteArray = TODO()

    companion object {
        /** Parses manifest bytes; throws [IllegalArgumentException] when a field is missing or invalid. */
        fun parse(bytes: ByteArray): Manifest = TODO()
    }
}
