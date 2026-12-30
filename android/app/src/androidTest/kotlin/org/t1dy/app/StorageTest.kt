package org.t1dy.app

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.t1dy.app.data.EncryptedDatabase
import org.t1dy.app.data.RoomObservationStore
import org.t1dy.app.data.SecretFile
import org.t1dy.app.data.ShareLogin
import org.t1dy.core.ClockEvidence
import org.t1dy.core.ClockReading
import org.t1dy.core.Intake
import org.t1dy.core.MilligramsPerDeciliter
import org.t1dy.core.SourceId
import org.t1dy.core.SourceSample
import org.t1dy.core.Trend
import org.t1dy.share.Credentials
import java.io.File
import java.time.Duration
import java.time.Instant

private val NOW: Instant = Instant.parse("2026-01-05T09:41:00Z")
private val SOURCE = SourceId("synthetic-source")

/** The files on a real Android device (AC-043, Q6). */
@RunWith(AndroidJUnit4::class)
class StorageTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.noBackupFilesDir, "storage-test")
    private val databaseFolder = context.getDatabasePath("test.db").parentFile!!
    private var database = newDatabase()
    private val store = RoomObservationStore { database.open() }

    private fun newDatabase() = EncryptedDatabase(context, "test.db", File(folder, "test-key"))

    private fun databaseFiles() = databaseFolder.listFiles().orEmpty().filter { it.name.startsWith("test.db") }

    @Before
    fun startEmpty() {
        folder.deleteRecursively()
        databaseFiles().forEach { it.delete() }
        folder.mkdirs()
    }

    @After
    fun clean() =
        runBlocking {
            database.close()
            startEmpty()
        }

    private fun sample(
        time: Instant?,
        value: Int = 115,
    ) = SourceSample(time, MilligramsPerDeciliter(value), Trend.FLAT)

    private suspend fun add(
        vararg samples: SourceSample,
        now: Instant = NOW,
    ) = store.add(Intake.of(SOURCE, samples.toList(), now), now)

    private suspend fun reopen() {
        database.close()
        database = newDatabase()
    }

    @Test
    fun readingsSurviveARestart() =
        runBlocking {
            add(sample(NOW - Duration.ofMinutes(5), 100), sample(NOW, 120))
            reopen()
            assertEquals(120, store.newest()?.glucose?.value)
            assertEquals(listOf(100, 120), store.since(NOW - Duration.ofHours(1)).map { it.glucose.value })
        }

    @Test
    fun aRepeatedReadingStaysAsItWas() =
        runBlocking {
            add(sample(NOW, 100))
            add(sample(NOW, 200))
            assertEquals(listOf(100), store.since(NOW).map { it.glucose.value })
        }

    @Test
    fun uncertainSamplesAreKeptApartOnce() =
        runBlocking {
            val ahead = sample(NOW + Duration.ofMinutes(6))
            repeat(2) { add(ahead, sample(null)) }
            assertNull(store.newest())
            assertEquals(
                setOf("TIME_IN_FUTURE", "TIME_MISSING"),
                database
                    .open()
                    .readings()
                    .quarantined()
                    .map { it.reason }
                    .toSet(),
            )
            assertEquals(
                2,
                database
                    .open()
                    .readings()
                    .quarantined()
                    .size,
            )

            add(ahead, now = NOW + Duration.ofMinutes(6))
            assertEquals(ahead.sampleTime, store.newest()?.sampleTime)
            assertEquals(
                listOf("TIME_MISSING"),
                database
                    .open()
                    .readings()
                    .quarantined()
                    .map { it.reason },
            )
        }

    @Test
    fun theClockEvidenceSurvivesARestart() =
        runBlocking {
            val evidence = ClockEvidence(ClockReading(NOW, Duration.ofHours(3), 7), futureSample = true)
            assertEquals(ClockEvidence.NONE, store.clockEvidence())
            store.saveClockEvidence(evidence)
            reopen()
            assertEquals(evidence, store.clockEvidence())
        }

    @Test
    fun theDatabaseFilesShowNothing() =
        runBlocking {
            add(sample(NOW))
            val plain = listOf("SQLite format 3", "observation", "synthetic-source")

            fun leaks() = databaseFiles().flatMap { file -> plain.filter { it in file.readBytes().toString(Charsets.ISO_8859_1) } }
            assertEquals(emptyList<String>(), leaks())
            database.close()
            assertTrue(databaseFiles().any { it.length() > 0 })
            assertEquals(emptyList<String>(), leaks())
        }

    @Test
    fun anUnreadableDatabaseIsSetAsideAndNotOverwritten() =
        runBlocking {
            add(sample(NOW))
            database.close()
            val original = File(databaseFolder, "test.db").apply { writeBytes(ByteArray(8192) { it.toByte() }) }.readBytes()
            database = newDatabase()
            assertNull(store.newest())
            add(sample(NOW, 90))
            assertEquals(90, store.newest()?.glucose?.value)
            val kept = databaseFiles().single { Regex("test\\.db\\.unreadable-\\d+").matches(it.name) }
            assertTrue(original.contentEquals(kept.readBytes()))
        }

    @Test
    fun aDatabaseWithoutItsKeyIsSetAside() =
        runBlocking {
            add(sample(NOW))
            database.close()
            File(folder, "test-key").delete()
            database = newDatabase()
            assertNull(store.newest())
            assertTrue(databaseFiles().any { it.name.startsWith("test.db.unreadable-") })
        }

    @Test
    fun damagedSecretsDoNotStopTheApp() =
        runBlocking {
            val file = File(folder, "test-login")
            val login = ShareLogin(SecretFile(file))
            add(sample(NOW))
            database.close()
            for (size in listOf(0, 5, 40)) {
                file.writeBytes(ByteArray(size))
                assertNull(login.usableCredentials())
                File(folder, "test-key").writeBytes(ByteArray(size))
                database = newDatabase()
                assertNull(store.newest())
                add(sample(NOW))
                database.close()
            }
            assertEquals(3, databaseFiles().count { Regex("test\\.db\\.unreadable-\\d+").matches(it.name) })
            login.delete()
        }

    @Test
    fun theLoginIsEncryptedAndALogoutDeletesIt() =
        runBlocking {
            val file = File(folder, "test-login")
            val login = ShareLogin(SecretFile(file))
            assertNull(login.usableCredentials())
            val credentials = Credentials("synthetic-user", "synthetic-password")
            login.save(credentials)
            assertEquals(credentials, ShareLogin(SecretFile(file)).usableCredentials())
            assertFalse("synthetic" in file.readBytes().toString(Charsets.ISO_8859_1))

            login.markRejected(Credentials("synthetic-user", "an-older-password"))
            assertEquals(credentials, login.usableCredentials())
            login.markRejected(credentials)
            assertNull(login.usableCredentials())
            assertEquals("synthetic-user", login.username())

            login.delete()
            assertNull(login.username())
            assertFalse(file.exists())
        }

    @Test
    fun aCopiedLoginOfAnotherFileIsUseless() =
        runBlocking {
            val file = File(folder, "test-login")
            ShareLogin(SecretFile(file)).save(Credentials("a", "b"))
            val copy = file.copyTo(File(folder, "test-copy"))
            assertNull(ShareLogin(SecretFile(copy)).username())
            SecretFile(copy).delete()
            SecretFile(file).delete()
        }
}
