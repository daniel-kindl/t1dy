package org.t1dy.app.data

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.room3.Room
import java.io.File
import java.security.GeneralSecurityException
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.zetetic.database.sqlcipher.driver.SQLCipherDriver

/**
 * The SQLCipher database of the readings. Its random key is in a [SecretFile].
 *
 * A database that its key does not open is set aside under a new name, never overwritten,
 * and T1Dy starts an empty one.
 */
class EncryptedDatabase(
    private val context: Context,
    private val name: String = "readings.db",
    private val keyFile: File = File(context.noBackupFilesDir, "database-key"),
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()
    private var database: ReadingDatabase? = null

    suspend fun open(): ReadingDatabase =
        mutex.withLock { database ?: withContext(dispatcher) { openOrStartNew() }.also { database = it } }

    suspend fun close() =
        mutex.withLock {
            database?.close()
            database = null
        }

    private suspend fun openOrStartNew(): ReadingDatabase =
        try {
            openWithStoredKey()
        } catch (error: SQLiteException) {
            if (!error.isUnreadable()) throw error
            setAside()
            openWithStoredKey()
        } catch (_: GeneralSecurityException) {
            setAside()
            openWithStoredKey()
        }

    private suspend fun openWithStoredKey(): ReadingDatabase {
        System.loadLibrary("sqlcipher")
        val path = context.getDatabasePath(name)
        val secret = SecretFile(keyFile)
        val key =
            secret.read() ?: run {
                // Without its key an old database is unreadable.
                if (path.exists()) setAside()
                ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it) }.also(secret::write)
            }
        // A raw key: it is random already, so the slow key derivation for passwords adds nothing.
        val rawKey = "x'${key.toHexString()}'".toByteArray()
        val database =
            Room
                .databaseBuilder(context, ReadingDatabase::class.java, path.absolutePath)
                .setDriver(SQLCipherDriver(rawKey, null, null))
                .build()
        try {
            database.readings().newest()
        } catch (error: SQLiteException) {
            database.close()
            throw error
        }
        return database
    }

    private fun setAside() {
        val stamp = System.currentTimeMillis()
        val path = context.getDatabasePath(name)
        for (suffix in listOf("", "-wal", "-shm")) {
            val file = File(path.path + suffix)
            if (file.exists()) check(file.renameTo(File("${path.path}.unreadable-$stamp$suffix")))
        }
        if (keyFile.exists()) check(keyFile.renameTo(File("${keyFile.path}.unreadable-$stamp")))
    }

    private fun SQLiteException.isUnreadable() =
        message.orEmpty().let { "code 26" in it || "code 11" in it || "not a database" in it || "malformed" in it }

    private companion object {
        const val KEY_BYTES = 32
    }
}
