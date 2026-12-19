package org.t1dy.prototype.update

import java.security.KeyPair
import java.security.PrivateKey
import java.security.PublicKey

/** ECDSA P-256 with SHA-256: available on every supported Android version and on the JDK. */
object Signatures {
    fun generate(): KeyPair = TODO()

    fun sign(key: PrivateKey, data: ByteArray): ByteArray = TODO()

    /** False for any signature that does not verify, including a malformed one. */
    fun verify(key: PublicKey, data: ByteArray, signature: ByteArray): Boolean = TODO()

    /** A public key from its Base64 X.509 encoding. */
    fun publicKey(base64: String): PublicKey = TODO()

    /** A private key from its Base64 PKCS#8 encoding. */
    fun privateKey(base64: String): PrivateKey = TODO()
}
