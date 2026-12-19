package org.t1dy.prototype.update.tools

import com.android.apksig.ApkVerifier
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

/** The signing certificate of an APK, checked with apksig, the verifier that `apksigner` uses. */
object ApkCertificate {
    sealed interface Result {
        data class Verified(val certSha256: String) : Result

        data class Invalid(val reason: String) : Result
    }

    fun read(apk: Path): Result {
        val result = ApkVerifier.Builder(apk.toFile()).build().verify()
        if (!result.isVerified) return Result.Invalid("signature does not verify: ${result.errors.joinToString()}")
        val certificates = result.signerCertificates
        if (certificates.size != 1) return Result.Invalid("expected one signer, found ${certificates.size}")
        val digest = MessageDigest.getInstance("SHA-256").digest(certificates.single().encoded)
        return Result.Verified(HexFormat.of().formatHex(digest))
    }
}
