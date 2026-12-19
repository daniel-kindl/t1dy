package org.t1dy.prototype.update.data

import android.database.SQLException
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.IOException

sealed interface Outcome {
    data class Current(val schema: Int) : Outcome

    data class Migrated(val from: Int, val to: Int, val fingerprint: Fingerprint) : Outcome

    /** The migration failed and the pre-update backup is back in place, with the same rows. */
    data class Restored(val from: Int, val error: String, val backup: BackupRecord) : Outcome

    data class Lost(val from: Int, val error: String, val restoreError: String) : Outcome
}

/**
 * Migrates the notes database to the schema of this build. Schema 2 rebuilds the table with a new
 * column in several statements without a transaction, as a large real migration may have to, so a
 * failure in the middle leaves the data damaged; recovery then needs the pre-update backup.
 */
object Migration {
    fun run(data: AppData, target: Int): Outcome {
        val from = data.schema()
        if (from >= target) return Outcome.Current(from)
        return try {
            data.open { db ->
                for (step in from + 1..target) migrateTo(db, step, data)
                Outcome.Migrated(from, target, AppData.fingerprint(db))
            }
        } catch (failed: SQLException) {
            restore(data, from, failed.toString())
        } catch (failed: IllegalStateException) {
            restore(data, from, failed.toString())
        }
    }

    private fun migrateTo(db: SQLiteDatabase, step: Int, data: AppData) {
        check(step == 2) { "no migration to schema $step" }
        db.execSQL("CREATE TABLE notes_v2(id INTEGER PRIMARY KEY, text TEXT NOT NULL, length INTEGER NOT NULL)")
        db.execSQL("INSERT INTO notes_v2(id, text, length) SELECT id, text, length(text) FROM notes")
        db.execSQL("DROP TABLE notes")
        check(!data.armed(Fault.MIGRATION)) { "injected migration failure after dropping the old table" }
        db.execSQL("ALTER TABLE notes_v2 RENAME TO notes")
        db.version = 2
    }

    private fun restore(data: AppData, from: Int, error: String): Outcome {
        val backup = Backup.latest(data, from) ?: return Outcome.Lost(from, error, "no backup of schema $from")
        return try {
            listOf("-journal", "-wal", "-shm").forEach { File(data.database.path + it).delete() }
            backup.file.copyTo(data.database, overwrite = true)
            val restored = data.fingerprint()
            if (restored != backup.fingerprint) {
                Outcome.Lost(from, error, "restored $restored, backup ${backup.fingerprint}")
            } else {
                Outcome.Restored(from, error, backup)
            }
        } catch (failed: IOException) {
            Outcome.Lost(from, error, failed.toString())
        }
    }
}
