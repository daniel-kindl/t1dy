package org.t1dy.prototype.update.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

/** P4 checks: a failed backup stops the update, a migration keeps the data, a failed one is restored. */
@RunWith(AndroidJUnit4::class)
class RecoveryTest {
    private lateinit var data: AppData

    @Before
    fun setUp() {
        val base = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "recovery-test")
        base.deleteRecursively()
        data = AppData(base)
        data.seed(20)
    }

    @After
    fun tearDown() {
        data.base.deleteRecursively()
    }

    @Test
    fun aMigrationKeepsEveryRow() {
        val before = data.fingerprint()
        Backup.create(data, versionCode = 1)
        val outcome = Migration.run(data, target = 2)
        assertEquals(Outcome.Migrated(1, 2, before), outcome)
        assertEquals(2, data.schema())
        assertEquals(before, data.fingerprint())
    }

    @Test
    fun aFailedBackupThrowsAndLeavesNoBackup() {
        data.arm(Fault.BACKUP)
        try {
            Backup.create(data, versionCode = 1)
            fail("backup did not fail")
        } catch (_: IOException) {
            // expected
        }
        assertNull(Backup.latest(data, schema = 1))
    }

    @Test
    fun aFailedMigrationIsRestoredFromTheBackup() {
        val before = data.fingerprint()
        val backup = Backup.create(data, versionCode = 1)
        data.arm(Fault.MIGRATION)
        val outcome = Migration.run(data, target = 2)
        assertTrue("outcome $outcome", outcome is Outcome.Restored)
        assertEquals(backup.file, (outcome as Outcome.Restored).backup.file)
        assertEquals(1, data.schema())
        assertEquals(before, data.fingerprint())
    }

    @Test
    fun aFailedMigrationWithoutABackupIsReportedLost() {
        data.arm(Fault.MIGRATION)
        val outcome = Migration.run(data, target = 2)
        assertTrue("outcome $outcome", outcome is Outcome.Lost)
    }

    @Test
    fun theNewestBackupOfTheSchemaIsUsed() {
        Backup.create(data, versionCode = 1)
        Thread.sleep(5)
        data.seed(1)
        val newer = Backup.create(data, versionCode = 1)
        assertEquals(newer.file, Backup.latest(data, schema = 1)?.file)
        assertFalse(Backup.latest(data, schema = 1)?.fingerprint?.rows == 20)
    }
}
