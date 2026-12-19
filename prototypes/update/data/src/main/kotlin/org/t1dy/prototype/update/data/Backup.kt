package org.t1dy.prototype.update.data

import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** A verified copy of the notes database, made before an update. */
data class BackupRecord(val file: File, val versionCode: Long, val schema: Int, val fingerprint: Fingerprint, val at: Long)

object Backup {
    /**
     * Copies the database, syncs it and checks that the copy holds the same rows. Any failure throws
     * [IOException], and the caller must not start the install.
     */
    fun create(data: AppData, versionCode: Long): BackupRecord {
        if (data.armed(Fault.BACKUP)) throw IOException("injected backup failure")
        val (schema, live) = data.open { it.version to AppData.fingerprint(it) }
        data.backups.mkdirs()
        val at = System.currentTimeMillis()
        val target = File(data.backups, "notes-v$versionCode-$at.db")
        val temp = File(data.backups, "${target.name}.tmp")
        data.database.inputStream().use { input ->
            FileOutputStream(temp).use { output ->
                input.copyTo(output)
                output.fd.sync()
            }
        }
        if (!temp.renameTo(target)) throw IOException("cannot rename ${temp.name}")
        val copied = SQLiteDatabase.openDatabase(target.path, null, SQLiteDatabase.OPEN_READONLY).use { AppData.fingerprint(it) }
        if (copied != live) {
            target.delete()
            throw IOException("backup copy differs: $copied, live $live")
        }
        val record = BackupRecord(target, versionCode, schema, live, at)
        File(data.backups, "${target.name}.json").writeText(
            JSONObject()
                .put("versionCode", versionCode)
                .put("schema", schema)
                .put("rows", live.rows)
                .put("sha256", live.sha256)
                .put("at", at)
                .toString(),
        )
        return record
    }

    /** The newest backup of the given schema, or null. */
    fun latest(data: AppData, schema: Int): BackupRecord? =
        data.backups.listFiles { file -> file.name.endsWith(".db.json") }
            .orEmpty()
            .map { meta ->
                val json = JSONObject(meta.readText())
                BackupRecord(
                    file = File(data.backups, meta.name.removeSuffix(".json")),
                    versionCode = json.getLong("versionCode"),
                    schema = json.getInt("schema"),
                    fingerprint = Fingerprint(json.getInt("rows"), json.getString("sha256")),
                    at = json.getLong("at"),
                )
            }
            .filter { it.schema == schema && it.file.isFile }
            .maxByOrNull { it.at }
}
