package org.t1dy.prototype.update

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SingleFlightTest {
    @Test
    fun `a second run while one is in flight is refused`() {
        val flight = SingleFlight()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val first = thread {
            flight.tryRun {
                started.countDown()
                release.await(5, TimeUnit.SECONDS)
            }
        }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        assertFalse(flight.tryRun { error("must not run") })
        release.countDown()
        first.join()
    }

    @Test
    fun `runs one after another are allowed, also after a failure`() {
        val flight = SingleFlight()
        var count = 0
        assertTrue(flight.tryRun { count++ })
        assertTrue(runCatching { flight.tryRun { error("boom") } }.isFailure)
        assertTrue(flight.tryRun { count++ })
        assertEquals(2, count)
    }
}
