package org.t1dy.app.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * A small file that only this app on this phone can read. An Android Keystore key, which
 * never leaves the phone, encrypts it with AES-256-GCM. The file name is authenticated, so
 * one secret cannot take the place of another.
 */
class SecretFile(
    private val file: File,
) {
    private val keyAlias = "t1dy-${file.name}"
    private val atomicFile = AtomicFile(file)

    /** The content, or null when there is none. Throws a [GeneralSecurityException] when it is not readable. */
    fun read(): ByteArray? {
        val sealed =
            try {
                atomicFile.readFully()
            } catch (_: FileNotFoundException) {
                return null
            }
        if (sealed.size <= IV_BYTES) throw GeneralSecurityException("The file is damaged")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
        cipher.updateAAD(file.name.toByteArray())
        return cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
    }

    fun write(content: ByteArray) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(file.name.toByteArray())
        val sealed = cipher.iv + cipher.doFinal(content)
        val stream = atomicFile.startWrite()
        try {
            stream.write(sealed)
            atomicFile.finishWrite(stream)
        } finally {
            // Does nothing after finishWrite.
            atomicFile.failWrite(stream)
        }
    }

    /** Deletes the content and its key, so a copy of the file is useless too. */
    fun delete() {
        atomicFile.delete()
        keyStore().deleteEntry(keyAlias)
    }

    private fun key(): SecretKey = keyStore().getKey(keyAlias, null) as SecretKey? ?: createKey()

    private fun createKey(): SecretKey {
        val spec =
            KeyGenParameterSpec
                .Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
    }

    private fun keyStore() = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_BITS = 256
        const val TAG_BITS = 128
        const val IV_BYTES = 12
    }
}
