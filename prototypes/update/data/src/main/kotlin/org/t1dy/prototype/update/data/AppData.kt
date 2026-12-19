package org.t1dy.prototype.update.data

import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.HexFormat

/** Faults that the checks switch on with a flag file, so a real update can be made to fail. */
enum class Fault(val file: String) { BACKUP("fail-backup"), MIGRATION("fail-migration") }

/** Content of the notes table, independent of the schema: row count and SHA-256 of `id|text` rows. */
data class Fingerprint(val rows: Int, val sha256: String) {
    override fun toString() = "$rows rows sha256=${sha256.take(SHORT_HASH)}"

    private companion object {
        const val SHORT_HASH = 12
    }
}

/**
 * The app data under one folder (the app's files folder on a device): the notes database, the
 * pre-update backups, the fault flags and the event log `out/update.jsonl`.
 */
class AppData(val base: File) {
    val database = File(base, "data/notes.db")
    val backups = File(base, "backup")
    private val control = File(base, "control")
    val log = File(base, "out/update.jsonl")

    fun armed(fault: Fault) = File(control, fault.file).exists()

    fun arm(fault: Fault) {
        control.mkdirs()
        File(control, fault.file).writeText("armed\n")
    }

    fun disarm() = Fault.entries.forEach { File(control, it.file).delete() }

    fun <T> open(block: (SQLiteDatabase) -> T): T {
        database.parentFile?.mkdirs()
        val db = SQLiteDatabase.openDatabase(database.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY)
        try {
            if (db.version == 0) {
                db.execSQL("CREATE TABLE notes(id INTEGER PRIMARY KEY, text TEXT NOT NULL)")
                db.version = 1
            }
            return block(db)
        } finally {
            db.close()
        }
    }

    fun schema(): Int = open { it.version }

    fun seed(count: Int) =
        open { db ->
            val first = db.compileStatement("SELECT COALESCE(MAX(id), 0) FROM notes").simpleQueryForLong() + 1
            db.beginTransaction()
            try {
                for (id in first until first + count) {
                    if (db.version >= 2) {
                        db.execSQL("INSERT INTO notes(id, text, length) VALUES (?, ?, ?)", arrayOf<Any>(id, "note $id", "note $id".length))
                    } else {
                        db.execSQL("INSERT INTO notes(id, text) VALUES (?, ?)", arrayOf<Any>(id, "note $id"))
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

    fun fingerprint(): Fingerprint = open { fingerprint(it) }

    /** Appends one JSON line with the time, the event and its fields. */
    fun event(name: String, vararg fields: Pair<String, Any?>) {
        log.parentFile?.mkdirs()
        val json = JSONObject().put("at", System.currentTimeMillis()).put("event", name)
        fields.forEach { (key, value) -> json.put(key, value?.toString()) }
        log.appendText("$json\n")
    }

    companion object {
        fun fingerprint(db: SQLiteDatabase): Fingerprint {
            val digest = MessageDigest.getInstance("SHA-256")
            var rows = 0
            db.rawQuery("SELECT id, text FROM notes ORDER BY id", null).use { cursor ->
                while (cursor.moveToNext()) {
                    digest.update("${cursor.getLong(0)}|${cursor.getString(1)}\n".toByteArray())
                    rows++
                }
            }
            return Fingerprint(rows, HexFormat.of().formatHex(digest.digest()))
        }
    }
}
