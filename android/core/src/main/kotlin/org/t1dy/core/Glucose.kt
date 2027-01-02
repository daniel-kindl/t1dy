package org.t1dy.core

import java.math.BigDecimal
import java.math.RoundingMode

/** A glucose value as the source sent it. Bands and thresholds always compare this value (Q2). */
@JvmInline
public value class MilligramsPerDeciliter(
    public val value: Int,
) {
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
        public fun of(glucose: MilligramsPerDeciliter): GlucoseBand =
            when {
                glucose.value < 54 -> URGENT_LOW
                glucose.value < 70 -> LOW
                glucose.value <= 180 -> IN_RANGE
                glucose.value <= 250 -> HIGH
                else -> VERY_HIGH
            }
    }
}

public enum class GlucoseUnit {
    MMOL_PER_LITER,
    MG_PER_DECILITER,
    ;

    /** The value for display only. A comparison never uses it. */
    public fun convert(glucose: MilligramsPerDeciliter): BigDecimal =
        when (this) {
            MMOL_PER_LITER -> glucose.value.toBigDecimal().divide(MG_PER_DL_IN_MMOL_PER_L, 1, RoundingMode.HALF_UP)
            MG_PER_DECILITER -> glucose.value.toBigDecimal()
        }

    private companion object {
        val MG_PER_DL_IN_MMOL_PER_L = BigDecimal("18.016")
    }
}
