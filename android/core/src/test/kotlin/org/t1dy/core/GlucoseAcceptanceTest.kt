package org.t1dy.core

import kotlin.test.Test
import kotlin.test.assertEquals

/** Protected acceptance test: AC-051, with the bands and the conversion of Q2. */
class GlucoseAcceptanceTest {
    @Test
    fun `bands change at the exact mg per dL values`() {
        val expected =
            mapOf(
                53 to GlucoseBand.URGENT_LOW,
                54 to GlucoseBand.LOW,
                69 to GlucoseBand.LOW,
                70 to GlucoseBand.IN_RANGE,
                180 to GlucoseBand.IN_RANGE,
                181 to GlucoseBand.HIGH,
                250 to GlucoseBand.HIGH,
                251 to GlucoseBand.VERY_HIGH,
            )
        assertEquals(expected, expected.mapValues { (value, _) -> GlucoseBand.of(mg(value)) })
    }

    @Test
    fun `a rounded value that matches a neighboring band label stays in its own band`() {
        val unit = GlucoseUnit.MMOL_PER_LITER
        assertEquals("10.0" to GlucoseBand.IN_RANGE, unit.convert(mg(180)).toString() to GlucoseBand.of(mg(180)))
        assertEquals("10.0" to GlucoseBand.HIGH, unit.convert(mg(181)).toString() to GlucoseBand.of(mg(181)))
        assertEquals("13.9" to GlucoseBand.VERY_HIGH, unit.convert(mg(251)).toString() to GlucoseBand.of(mg(251)))
    }

    @Test
    fun `mmol per liter has one decimal and mg per dL is the value as received`() {
        assertEquals("3.9", GlucoseUnit.MMOL_PER_LITER.convert(mg(70)).toString())
        assertEquals("3.0", GlucoseUnit.MMOL_PER_LITER.convert(mg(54)).toString())
        assertEquals("6.4", GlucoseUnit.MMOL_PER_LITER.convert(mg(115)).toString())
        assertEquals("115", GlucoseUnit.MG_PER_DECILITER.convert(mg(115)).toString())
    }
}
