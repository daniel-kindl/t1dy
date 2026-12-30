package org.t1dy.core

import java.time.Duration

/** Why a source gave no readings. Each kind that T1Dy can name is a distinct state (AC-038). */
public enum class SourceFailure {
    OFFLINE,
    LOGIN_FAILED,
    BUSY,
    SOURCE_PROBLEM,
    UNKNOWN,
}

public sealed interface SourceResult {
    public data class Samples(val samples: List<SourceSample>) : SourceResult

    public data class Failed(val failure: SourceFailure) : SourceResult
}

/** A replaceable source of glucose readings (R-001). A failure is a result, never an exception. */
public interface GlucoseSource {
    public val id: SourceId

    /** The samples of the last [window], in any order. */
    public suspend fun latest(window: Duration): SourceResult
}
