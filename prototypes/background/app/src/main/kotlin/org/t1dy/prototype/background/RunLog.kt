package org.t1dy.prototype.background

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * An append-only JSON Lines file in app storage, synced per record, so a
 * crash or a reboot loses at most the record being written. Pull it with
 * `adb exec-out run-as org.t1dy.prototype.background cat files/out/<name>`.
 */
class RunLog(private val file: File) {
    fun append(record: JsonObject) {
        synchronized(LOCK) {
            file.parentFile?.mkdirs()
            FileOutputStream(file, true).use { stream ->
                stream.write((record.toString() + "\n").toByteArray())
                stream.fd.sync()
            }
        }
    }

    fun read(): List<JsonObject> = synchronized(LOCK) {
        if (file.exists()) file.readLines().filter { it.isNotBlank() }.map { Json.parseToJsonElement(it).jsonObject } else emptyList()
    }

    companion object {
        private val LOCK = Any()

        fun attempts(context: Context) = RunLog(File(context.filesDir, "out/attempts.jsonl"))

        fun alerts(context: Context) = RunLog(File(context.filesDir, "out/alerts.jsonl"))
    }
}
