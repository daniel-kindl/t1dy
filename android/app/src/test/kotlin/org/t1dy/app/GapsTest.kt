package org.t1dy.app

import org.junit.Assert.assertEquals
import org.junit.Test
import org.t1dy.app.ui.gaps
import org.t1dy.core.MilligramsPerDeciliter
import org.t1dy.core.Observation
import org.t1dy.core.SourceId
import org.t1dy.core.Trend
import java.time.Duration
import java.time.Instant

class GapsTest {
    private val end = Instant.parse("2026-01-05T09:00:00Z")
    private val start = end - Duration.ofHours(3)

    private fun history(vararg minutesOld: Int) =
        minutesOld.map {
            Observation(SourceId("test"), end - Duration.ofMinutes(it.toLong()), MilligramsPerDeciliter(100), Trend.FLAT)
        }

    /** The gaps as minutes before the end. */
    private fun found(
        history: List<Observation>,
        current: Boolean,
    ) = gaps(history, start, end, current).map { (from, to) ->
        Duration.between(from, end).toMinutes().toInt() to Duration.between(to, end).toMinutes().toInt()
    }

    @Test
    fun `complete readings have no gap`() {
        assertEquals(emptyList<Pair<Int, Int>>(), found(history(*(178 downTo 3 step 5).toList().toIntArray()), current = true))
    }

    @Test
    fun `one missing reading is a gap, also at the start`() {
        assertEquals(listOf(180 to 13), found(history(13, 8, 3), current = true))
        assertEquals(listOf(180 to 18, 18 to 8), found(history(18, 8, 3), current = true))
    }

    @Test
    fun `the time since an old reading is a gap`() {
        assertEquals(listOf(180 to 14, 14 to 0), found(history(14), current = false))
    }

    @Test
    fun `without readings all is a gap`() {
        assertEquals(listOf(180 to 0), found(emptyList(), current = false))
    }
}
