package org.t1dy.prototype.share

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * An append-only JSON Lines log, one event a line, flushed per event so that
 * a crash loses at most the event being written. It holds times and failure
 * kinds only: no glucose value, credential, account ID or session ID.
 */
class EventLog(val file: Path) {
    fun append(event: JsonObject) {
        Files.createDirectories(file.toAbsolutePath().parent)
        Files.writeString(
            file,
            event.toString() + "\n",
            StandardOpenOption.CREATE,
            StandardOpenOption.APPEND,
            StandardOpenOption.WRITE,
            StandardOpenOption.SYNC,
        )
    }

    fun read(): List<JsonObject> = read(file)

    companion object {
        const val FILE_NAME = "events.jsonl"

        fun read(file: Path): List<JsonObject> =
            if (Files.exists(file)) {
                Files.readAllLines(file).filter { it.isNotBlank() }.map { Json.parseToJsonElement(it).jsonObject }
            } else {
                emptyList()
            }
    }
}
