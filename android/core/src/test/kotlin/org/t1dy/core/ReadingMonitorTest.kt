package org.t1dy.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class ReadingMonitorTest {
    private class Store(
        private var evidence: ClockEvidence = ClockEvidence.NONE,
        /** Holds each write of the clock evidence. */
        private val written: CompletableDeferred<Unit> = CompletableDeferred(Unit),
    ) : ObservationStore {
        val readings = mutableListOf<Observation>()

        override suspend fun add(
            intake: Intake,
            receivedAt: Instant,
        ) {
            readings += intake.accepted
        }

        override suspend fun newest() = readings.maxByOrNull { it.sampleTime }

        override suspend fun since(start: Instant) = readings.filter { it.sampleTime >= start }

        override suspend fun clockEvidence() = evidence

        override suspend fun saveClockEvidence(evidence: ClockEvidence) {
            this.evidence = evidence
            written.await()
        }
    }

    private class Source : GlucoseSource {
        override val id = SOURCE
        var answer: suspend () -> SourceResult = { SourceResult.Failed(SourceFailure.UNKNOWN) }

        override suspend fun latest(window: Duration) = answer()

        fun serve(
            sampleTime: Instant,
            answeredAt: Instant?,
        ) {
            answer = { SourceResult.Samples(listOf(SourceSample(sampleTime, mg(115), Trend.FLAT)), answeredAt) }
        }
    }

    private val source = Source()
    private val store = Store()
    private var now = clockAt(NOW)

    private fun monitor(store: Store = this.store) = ReadingMonitor(source, store, { now }, MutableStateFlow(true))

    private fun ReadingMonitor.cause() = assertIs<Screen.NoReading>(screen.value).cause

    private fun afterBoot(minutes: Long) = Duration.ofHours(5) + minutes(minutes)

    @Test
    fun `an answer from the future counts also when the app is hidden while it is stored`() =
        runTest {
            val written = CompletableDeferred<Unit>()
            val slow = Store(ClockEvidence(now, futureSample = false), written)
            slow.readings += observation(minutes(1))
            source.serve(NOW + minutes(6), answeredAt = null)
            val monitor = monitor(slow)
            val refresh = launch { monitor.refresh() }
            runCurrent()
            refresh.cancel()
            written.complete(Unit)
            refresh.join()
            monitor.evaluate()
            assertEquals(NoReadingCause.CLOCK_WRONG, monitor.cause())
        }

    @Test
    fun `a late reading does not make a clock that was set back look right`() =
        runTest {
            val monitor = monitor()
            source.serve(NOW, answeredAt = NOW)
            monitor.refresh()
            assertIs<Screen.Current>(monitor.screen.value)

            now = clockAt(NOW + minutes(8), afterBoot(30))
            source.serve(NOW + minutes(5), answeredAt = NOW + minutes(30))
            monitor.refresh()
            assertEquals(NoReadingCause.CLOCK_WRONG, monitor.cause())

            now = clockAt(NOW + minutes(31), afterBoot(31))
            source.serve(NOW + minutes(30), answeredAt = NOW + minutes(31))
            monitor.refresh()
            assertIs<Screen.Current>(monitor.screen.value)
        }

    @Test
    fun `a clock that was set back by a few minutes is trusted only when the server agrees`() =
        runTest {
            val monitor = monitor()
            source.serve(NOW, answeredAt = NOW)
            monitor.refresh()
            now = clockAt(NOW + minutes(5), afterBoot(9))
            source.serve(NOW + minutes(5), answeredAt = NOW + minutes(9))
            monitor.refresh()
            assertEquals(NoReadingCause.CLOCK_WRONG, monitor.cause())
        }

    @Test
    fun `the time of the server shows a slow clock although no sample is ahead`() =
        runTest {
            val monitor = monitor()
            source.serve(NOW - minutes(2), answeredAt = NOW + minutes(20))
            monitor.refresh()
            assertEquals(NoReadingCause.CLOCK_WRONG, monitor.cause())
        }

    @Test
    fun `after a restart of the phone a stored reading is current only when the source answers`() =
        runTest {
            source.serve(NOW, answeredAt = NOW)
            monitor().refresh()

            now = clockAt(NOW + minutes(2), seconds(40), bootCount = 2)
            source.answer = { SourceResult.Failed(SourceFailure.UNKNOWN) }
            val restarted = monitor()
            restarted.refresh()
            assertEquals(NoReadingCause.UNKNOWN, restarted.cause())

            source.serve(NOW, answeredAt = NOW + minutes(2))
            restarted.refresh()
            assertIs<Screen.Current>(restarted.screen.value)
        }

    @Test
    fun `a reading leaves the screen at its limit and not at the next full second`() =
        runTest {
            store.readings += observation(minutes(9) + Duration.ofMillis(500))
            source.answer = { awaitCancellation() }
            val evidence = ClockEvidence(clockAt(NOW), futureSample = false)
            store.saveClockEvidence(evidence)
            val clock = { clockAt(NOW + Duration.ofMillis(currentTime), Duration.ofHours(5) + Duration.ofMillis(currentTime)) }
            val monitor = ReadingMonitor(source, store, clock, MutableStateFlow(true))
            backgroundScope.launch { monitor.watch() }
            runCurrent()
            advanceTimeBy(59_500)
            runCurrent()
            assertIs<Screen.Current>(monitor.screen.value)
            advanceTimeBy(1)
            runCurrent()
            assertIs<Screen.Loading>(monitor.screen.value)
        }
}
