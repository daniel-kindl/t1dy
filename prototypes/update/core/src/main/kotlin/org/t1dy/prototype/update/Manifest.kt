package org.t1dy.prototype.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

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
    fun toJson(): ByteArray =
        buildJsonObject {
            put("packageName", packageName)
            put("versionCode", versionCode)
            put("versionName", versionName)
            put("apk", apk)
            put("size", size)
            put("sha256", sha256)
            put("certSha256", certSha256)
        }.toString().toByteArray(Charsets.UTF_8)

    companion object {
        private val hex = Regex("^[0-9a-f]{64}$")
        private val assetName = Regex("^[A-Za-z0-9._-]+\\.apk$")

        /** Parses manifest bytes; throws [IllegalArgumentException] when a field is missing or invalid. */
        fun parse(bytes: ByteArray): Manifest {
            val json = try {
                Json.parseToJsonElement(String(bytes, Charsets.UTF_8)).jsonObject
            } catch (invalid: kotlinx.serialization.SerializationException) {
                throw IllegalArgumentException("not JSON: ${invalid.message}", invalid)
            }
            val manifest = Manifest(
                packageName = json.text("packageName"),
                versionCode = json.number("versionCode"),
                versionName = json.text("versionName"),
                apk = json.text("apk"),
                size = json.number("size"),
                sha256 = json.text("sha256"),
                certSha256 = json.text("certSha256"),
            )
            require(manifest.versionCode > 0) { "versionCode must be positive" }
            require(manifest.size > 0) { "size must be positive" }
            require(assetName.matches(manifest.apk)) { "apk must be a plain .apk asset name" }
            require(hex.matches(manifest.sha256)) { "sha256 must be 64 lowercase hex digits" }
            require(hex.matches(manifest.certSha256)) { "certSha256 must be 64 lowercase hex digits" }
            return manifest
        }

        private fun JsonObject.field(name: String): JsonPrimitive =
            (this[name] as? JsonPrimitive) ?: throw IllegalArgumentException("missing $name")

        private fun JsonObject.text(name: String): String =
            field(name).takeIf { it.isString }?.content ?: throw IllegalArgumentException("$name must be a string")

        private fun JsonObject.number(name: String): Long =
            field(name).takeUnless { it.isString }?.longOrNull ?: throw IllegalArgumentException("$name must be an integer")
    }
}
