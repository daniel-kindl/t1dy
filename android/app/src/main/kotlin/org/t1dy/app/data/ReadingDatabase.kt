package org.t1dy.app.data

import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.Transaction
import androidx.room3.Upsert

/** An accepted reading, in mg/dL as received (Q2). Source and sample time identify it (Q6). */
@Entity(tableName = "observation", primaryKeys = ["source", "sampleTime"], indices = [Index("sampleTime")])
data class ObservationRow(
    val source: String,
    val sampleTime: Long,
    val milligramsPerDeciliter: Int,
    val trend: String,
    val receivedAt: Long,
)

/** A sample with an uncertain time. [identity] keeps a repeated sample from filling the table. */
@Entity(tableName = "quarantined_sample", primaryKeys = ["source", "identity"])
data class QuarantinedRow(
    val source: String,
    val identity: String,
    val sampleTime: Long?,
    val milligramsPerDeciliter: Int,
    val trend: String,
    val reason: String,
    val receivedAt: Long,
)

/** The one row about the phone clock. */
@Entity(tableName = "clock_evidence")
data class ClockEvidenceRow(
    @PrimaryKey val id: Int,
    val wall: Long?,
    val sinceBoot: Long?,
    val bootCount: Int?,
    val futureSample: Boolean,
)

@Dao
interface ReadingDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addObservations(rows: List<ObservationRow>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addQuarantined(rows: List<QuarantinedRow>)

    @Query("DELETE FROM quarantined_sample WHERE source = :source AND sampleTime IN (:sampleTimes)")
    suspend fun release(
        source: String,
        sampleTimes: List<Long>,
    )

    /** Adds samples. A quarantined sample that arrives again with a time in order is released. */
    @Transaction
    suspend fun add(
        accepted: List<ObservationRow>,
        quarantined: List<QuarantinedRow>,
    ) {
        addObservations(accepted)
        addQuarantined(quarantined)
        accepted.groupBy { it.source }.forEach { (source, rows) -> release(source, rows.map { it.sampleTime }) }
    }

    @Query("SELECT * FROM observation ORDER BY sampleTime DESC LIMIT 1")
    suspend fun newest(): ObservationRow?

    @Query("SELECT * FROM observation WHERE sampleTime >= :start ORDER BY sampleTime")
    suspend fun since(start: Long): List<ObservationRow>

    @Query("SELECT * FROM quarantined_sample ORDER BY receivedAt")
    suspend fun quarantined(): List<QuarantinedRow>

    @Query("SELECT * FROM clock_evidence LIMIT 1")
    suspend fun clockEvidence(): ClockEvidenceRow?

    @Upsert
    suspend fun saveClockEvidence(row: ClockEvidenceRow)
}

@Database(entities = [ObservationRow::class, QuarantinedRow::class, ClockEvidenceRow::class], version = 1)
abstract class ReadingDatabase : RoomDatabase() {
    abstract fun readings(): ReadingDao
}
