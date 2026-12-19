package org.t1dy.prototype.update.tools

import org.t1dy.prototype.update.Manifest
import org.t1dy.prototype.update.Signatures
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.security.PrivateKey
import java.util.Base64
import java.util.HexFormat

/** Writes one release folder `<root>/<tag>/`: the APK asset, `manifest.json` and `manifest.json.sig`. */
object Release {
    fun publish(
        root: Path,
        tag: String,
        apk: Path,
        key: PrivateKey,
        packageName: String,
        versionCode: Long,
        versionName: String,
        certSha256: String,
    ): Manifest {
        val dir = Files.createDirectories(root.resolve(tag))
        val assetName = apk.fileName.toString()
        val asset = dir.resolve(assetName)
        if (asset != apk) Files.copy(apk, asset, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        val manifest = Manifest(packageName, versionCode, versionName, assetName, Files.size(asset), sha256(asset), certSha256)
        val bytes = manifest.toJson()
        Files.write(dir.resolve("manifest.json"), bytes)
        Files.writeString(dir.resolve("manifest.json.sig"), Base64.getEncoder().encodeToString(Signatures.sign(key, bytes)))
        return manifest
    }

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

    private const val BUFFER = 64 * 1024
}
