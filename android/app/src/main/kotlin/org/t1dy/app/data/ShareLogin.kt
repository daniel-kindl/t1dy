package org.t1dy.app.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.t1dy.share.Credentials
import org.t1dy.share.ShareAccount
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.GeneralSecurityException

/** The part of the login that the screens need. */
interface LoginStore {
    /** The name of the account, also when Share rejected its password. Null means logged out. */
    suspend fun username(): String?

    suspend fun save(credentials: Credentials)

    suspend fun delete()
}

/** The Share login on this phone, encrypted. It is never logged, backed up or exported. */
class ShareLogin(
    private val file: SecretFile,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ShareAccount,
    LoginStore {
    private val oneAtATime = Mutex()

    private class Entry(
        val credentials: Credentials,
        val rejected: Boolean,
    )

    override suspend fun usableCredentials() = oneAtATime.withLock { read() }?.takeUnless { it.rejected }?.credentials

    override suspend fun username(): String? = oneAtATime.withLock { read() }?.credentials?.username

    override suspend fun markRejected(credentials: Credentials) =
        oneAtATime.withLock {
            // The person can have logged out, or in with another password, while Share answered.
            if (read()?.credentials == credentials) write(Entry(credentials, rejected = true))
        }

    override suspend fun save(credentials: Credentials) = oneAtATime.withLock { write(Entry(credentials, rejected = false)) }

    override suspend fun delete() = oneAtATime.withLock { withContext(dispatcher) { file.delete() } }

    private suspend fun read(): Entry? =
        withContext(dispatcher) {
            try {
                file.read()?.let { content ->
                    DataInputStream(ByteArrayInputStream(content)).use {
                        val credentials = Credentials(it.readUTF(), it.readUTF())
                        Entry(credentials, it.readBoolean())
                    }
                }
            } catch (_: GeneralSecurityException) {
                // The Keystore key is gone or does not fit: the person logs in again.
                null
            }
        }

    private suspend fun write(entry: Entry) =
        withContext(dispatcher) {
            val content = ByteArrayOutputStream()
            DataOutputStream(content).use {
                it.writeUTF(entry.credentials.username)
                it.writeUTF(entry.credentials.password)
                it.writeBoolean(entry.rejected)
            }
            file.write(content.toByteArray())
        }
}
