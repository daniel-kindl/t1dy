package org.t1dy.core

import java.time.Instant

/** Keeps the readings on the phone. */
public interface ObservationStore {
    /** Adds samples. A reading with a known source and sample time stays as it is (Q6). */
    public suspend fun add(
        intake: Intake,
        receivedAt: Instant,
    )

    public suspend fun newest(): Observation?

    /** The readings from [start] on, oldest first. */
    public suspend fun since(start: Instant): List<Observation>

    public suspend fun clockEvidence(): ClockEvidence

    public suspend fun saveClockEvidence(evidence: ClockEvidence)
}
