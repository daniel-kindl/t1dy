package org.t1dy.prototype.update.tools

import org.t1dy.prototype.update.Manifest
import org.t1dy.prototype.update.Signatures
import org.t1dy.prototype.update.UpdateClient
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.PrivateKey
import java.util.Base64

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
        if (asset != apk) Files.copy(apk, asset, StandardCopyOption.REPLACE_EXISTING)
        val manifest = Manifest(packageName, versionCode, versionName, assetName, Files.size(asset), sha256(asset), certSha256)
        val bytes = manifest.toJson()
        Files.write(dir.resolve("manifest.json"), bytes)
        Files.writeString(dir.resolve("manifest.json.sig"), Base64.getEncoder().encodeToString(Signatures.sign(key, bytes)))
        return manifest
    }

    fun sha256(file: Path): String = UpdateClient.sha256(file)
}
