package org.t1dy.prototype.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import org.t1dy.prototype.update.data.AppData
import org.t1dy.prototype.update.data.Backup
import java.io.File
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import java.util.HexFormat

/**
 * The phone update flow: verify the manifest, download with resume, verify the package and its
 * signing certificate, back up, and only then open an installer session that needs the user's
 * confirmation. Each step logs to `files/out/update.jsonl`; a rejection never reaches the installer.
 */
object Updater {
    // One flow at a time: a second request could otherwise replace the verified APK before the install.
    private val flight = SingleFlight()

    fun run(context: Context, manifestUrl: String) {
        if (!flight.tryRun { verifyAndInstall(context, manifestUrl) }) {
            AppData(context.filesDir).event("busy", "url" to manifestUrl)
        }
    }

    private fun verifyAndInstall(context: Context, manifestUrl: String) {
        val data = AppData(context.filesDir)
        val installed = installedVersionCode(context)
        data.event("check_start", "url" to manifestUrl, "installed" to installed)
        try {
            if (BuildConfig.MANIFEST_PUBLIC_KEY.isEmpty()) {
                data.event("rejected", "reason" to "NO_PUBLIC_KEY")
                return
            }
            val client = UpdateClient(Signatures.publicKey(BuildConfig.MANIFEST_PUBLIC_KEY))
            val available = when (val check = client.check(URI(manifestUrl), context.packageName, installed)) {
                is Check.Rejected -> return rejected(context, data, check.reason.name, check.detail)
                is Check.Available -> check
            }
            data.event("manifest_verified", "versionCode" to available.manifest.versionCode)
            val apk = when (val download = client.download(available, File(context.cacheDir, "update").toPath())) {
                is Download.Interrupted -> {
                    data.event("interrupted", "bytesOnDisk" to download.bytesOnDisk, "cause" to download.cause)
                    return
                }
                is Download.Rejected -> return rejected(context, data, download.reason.name, download.detail)
                is Download.Complete -> {
                    data.event("downloaded", "resumedFrom" to download.resumedFrom, "size" to available.manifest.size)
                    download.apk.toFile()
                }
            }
            val ownCert = certificate(context, null)
            val apkCert = certificate(context, apk)
            if (apkCert == null || apkCert != ownCert || apkCert != available.manifest.certSha256) {
                apk.delete()
                return rejected(context, data, "WRONG_CERTIFICATE", "package $apkCert, installed $ownCert, manifest ${available.manifest.certSha256}")
            }
            val backup = try {
                Backup.create(data, installed)
            } catch (failed: IOException) {
                apk.delete()
                data.event("backup_failed", "error" to failed.message, "sessions" to context.packageManager.packageInstaller.mySessions.size)
                return
            }
            data.event("backup_ok", "file" to backup.file.name, "fingerprint" to backup.fingerprint)
            install(context, data, apk)
        } catch (failed: IOException) {
            data.event("error", "error" to failed.toString())
        }
    }

    private fun rejected(context: Context, data: AppData, reason: String, detail: String) {
        data.event("rejected", "reason" to reason, "detail" to detail, "sessions" to context.packageManager.packageInstaller.mySessions.size)
    }

    private fun install(context: Context, data: AppData, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            // No silent installation (R-049): the system must ask the user even when it could skip it.
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        val id = installer.createSession(params)
        data.event("session_created", "session" to id)
        installer.openSession(id).use { session ->
            apk.inputStream().use { input ->
                session.openWrite("update.apk", 0, apk.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }
            val intent = Intent(context, InstallReceiver::class.java)
            val pending = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            session.commit(pending.intentSender)
        }
        data.event("committed", "session" to id)
    }

    fun installedVersionCode(context: Context): Long =
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode

    /** SHA-256 of the single signing certificate of the installed app (apk null) or of an APK file. */
    fun certificate(context: Context, apk: File?): String? {
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val info = if (apk == null) {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            context.packageManager.getPackageArchiveInfo(apk.path, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } ?: return null
        val signing = info.signingInfo ?: return null
        if (signing.hasMultipleSigners()) return null
        val cert = signing.signingCertificateHistory?.lastOrNull() ?: return null
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(cert.toByteArray()))
    }
}
