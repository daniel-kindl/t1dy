package org.t1dy.prototype.update

import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** ECDSA P-256 with SHA-256: available on every supported Android version and on the JDK. */
object Signatures {
    private const val ALGORITHM = "SHA256withECDSA"

    fun generate(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    fun sign(key: PrivateKey, data: ByteArray): ByteArray =
        Signature.getInstance(ALGORITHM).run {
            initSign(key)
            update(data)
            sign()
        }

    /** False for any signature that does not verify, including a malformed one. */
    fun verify(key: PublicKey, data: ByteArray, signature: ByteArray): Boolean =
        try {
            Signature.getInstance(ALGORITHM).run {
                initVerify(key)
                update(data)
                verify(signature)
            }
        } catch (_: GeneralSecurityException) {
            false
        }

    /** A public key from its Base64 X.509 encoding. */
    fun publicKey(base64: String): PublicKey =
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(base64.trim())))

    /** A private key from its Base64 PKCS#8 encoding. */
    fun privateKey(base64: String): PrivateKey =
        KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64.trim())))

    fun encode(key: java.security.Key): String = Base64.getEncoder().encodeToString(key.encoded)
}
