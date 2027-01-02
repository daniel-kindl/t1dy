package org.t1dy.app.data

import org.t1dy.core.ClockEvidence
import org.t1dy.core.ClockReading
import org.t1dy.core.Intake
import org.t1dy.core.MilligramsPerDeciliter
import org.t1dy.core.Observation
import org.t1dy.core.ObservationStore
import org.t1dy.core.QuarantinedSample
import org.t1dy.core.SourceId
import org.t1dy.core.Trend
import java.time.Duration
import java.time.Instant

/** Keeps the readings in the encrypted database. [open] opens it on the first use. */
class RoomObservationStore(
    private val open: suspend () -> ReadingDatabase,
) : ObservationStore {
    override suspend fun add(
        intake: Intake,
        receivedAt: Instant,
    ) {
        val time = receivedAt.toEpochMilli()
        open().readings().add(
            intake.accepted.map { it.toRow(time) },
            intake.quarantined.map { it.toRow(time) },
        )
    }

    override suspend fun newest() = open().readings().newest()?.toObservation()

    override suspend fun since(start: Instant) = open().readings().since(start.toEpochMilli()).map { it.toObservation() }

    override suspend fun clockEvidence(): ClockEvidence {
        val row = open().readings().clockEvidence() ?: return ClockEvidence.NONE
        val reference =
            if (row.wall != null && row.sinceBoot != null && row.bootCount != null) {
                ClockReading(Instant.ofEpochMilli(row.wall), Duration.ofMillis(row.sinceBoot), row.bootCount)
            } else {
                null
            }
        return ClockEvidence(reference, row.futureSample)
    }

    override suspend fun saveClockEvidence(evidence: ClockEvidence) {
        val reference = evidence.reference
        open().readings().saveClockEvidence(
            ClockEvidenceRow(
                id = 0,
                wall = reference?.wall?.toEpochMilli(),
                sinceBoot = reference?.sinceBoot?.toMillis(),
                bootCount = reference?.bootCount,
                futureSample = evidence.futureSample,
            ),
        )
    }

    private fun Observation.toRow(receivedAt: Long) =
        ObservationRow(source.value, sampleTime.toEpochMilli(), glucose.value, trend.name, receivedAt)

    private fun ObservationRow.toObservation() =
        Observation(
            SourceId(source),
            Instant.ofEpochMilli(sampleTime),
            MilligramsPerDeciliter(milligramsPerDeciliter),
            Trend.valueOf(trend),
        )

    private fun QuarantinedSample.toRow(receivedAt: Long): QuarantinedRow {
        val time = sample.sampleTime?.toEpochMilli()
        val value = sample.glucose.value
        return QuarantinedRow(
            source = source.value,
            identity = time?.toString() ?: "no-time:$value:${sample.trend}",
            sampleTime = time,
            milligramsPerDeciliter = value,
            trend = sample.trend.name,
            reason = reason.name,
            receivedAt = receivedAt,
        )
    }
}
