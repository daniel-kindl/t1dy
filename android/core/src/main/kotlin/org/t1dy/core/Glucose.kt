package org.t1dy.core

import java.math.BigDecimal
import java.math.RoundingMode

/** A glucose value as the source sent it. Bands and thresholds always compare this value (Q2). */
@JvmInline
public value class MilligramsPerDeciliter(public val value: Int) {
    init {
        require(value > 0) { "A glucose value is positive" }
    }
}

/** The bands of Q2, in mg/dL. */
public enum class GlucoseBand {
    URGENT_LOW,
    LOW,
    IN_RANGE,
    HIGH,
    VERY_HIGH,
    ;

    public companion object {
        public fun of(glucose: MilligramsPerDeciliter): GlucoseBand = TODO()
    }
}

public enum class GlucoseUnit {
    MMOL_PER_LITER,
    MG_PER_DECILITER,
    ;

    /** The value for display only. A comparison never uses it. */
    public fun convert(glucose: MilligramsPerDeciliter): BigDecimal = TODO()
}
