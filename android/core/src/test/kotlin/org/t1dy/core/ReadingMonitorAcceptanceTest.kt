package org.t1dy.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Protected acceptance test: injected failures under virtual time (AC-001, AC-038, AC-042). */
@OptIn(ExperimentalCoroutinesApi::class)
class ReadingMonitorAcceptanceTest {
    private class ScriptedSource(
        override val id: SourceId = SOURCE,
    ) : GlucoseSource {
        var answer: suspend () -> SourceResult = { SourceResult.Samples(emptyList()) }
        var calls = 0

        override suspend fun latest(window: Duration): SourceResult {
            calls++
            return answer()
        }
    }

    private class MemoryStore : ObservationStore {
        val observations = sortedMapOf<Instant, Observation>()
        val quarantined = mutableSetOf<QuarantinedSample>()
        var evidence = ClockEvidence.NONE

        override suspend fun add(
            intake: Intake,
            receivedAt: Instant,
        ) {
            intake.accepted.forEach { observations.putIfAbsent(it.sampleTime, it) }
            quarantined += intake.quarantined
        }

        override suspend fun newest() = observations.values.lastOrNull()

        override suspend fun since(start: Instant) = observations.values.filter { it.sampleTime >= start }

        override suspend fun clockEvidence() = evidence

        override suspend fun saveClockEvidence(evidence: ClockEvidence) {
            this.evidence = evidence
        }
    }

    private class Phone(
        private val scope: TestScope,
    ) {
        val source = ScriptedSource()
        val store = MemoryStore()
        val online = MutableStateFlow(true)
        var wallShift: Duration = Duration.ZERO
        val monitor = newMonitor()

        val now: Instant get() = NOW + Duration.ofMillis(scope.currentTime)

        fun newMonitor(from: GlucoseSource = source) =
            ReadingMonitor(
                from,
                store,
                { ClockReading(now + wallShift, Duration.ofHours(5) + Duration.ofMillis(scope.currentTime), 1) },
                online,
            )

        fun open() {
            scope.backgroundScope.launch { monitor.watch() }
            scope.runCurrent()
        }

        fun advance(by: Duration) {
            scope.advanceTimeBy(by.toMillis())
            scope.runCurrent()
        }

        /** Share has one reading that is [age] old now. */
        fun serveReading(age: Duration = Duration.ZERO) {
            val sample = SourceSample(now - age, mg(115), Trend.FLAT)
            source.answer = { SourceResult.Samples(listOf(sample)) }
        }

        fun cause() = assertIs<Screen.NoReading>(monitor.screen.value).cause
    }

    @Test
    fun `the source is read at once and then every 5 minutes`() =
        runTest {
            val phone = Phone(this)
            phone.serveReading()
            phone.open()
            assertEquals(1, phone.source.calls)
            phone.advance(minutes(5) - seconds(1))
            assertEquals(1, phone.source.calls)
            phone.advance(seconds(1))
            assertEquals(2, phone.source.calls)
        }

    @Test
    fun `the age grows and the reading turns old without any new answer`() =
        runTest {
            val phone = Phone(this)
            phone.serveReading()
            phone.open()
            phone.source.answer = { SourceResult.Failed(SourceFailure.OFFLINE) }
            phone.online.value = false
            phone.advance(minutes(3))
            assertEquals(minutes(3), assertIs<Screen.Current>(phone.monitor.screen.value).age)
            phone.advance(minutes(7))
            assertIs<Screen.Current>(phone.monitor.screen.value)
            phone.advance(seconds(1))
            assertEquals(NoReadingCause.OFFLINE, phone.cause())
        }

    @Test
    fun `a hanging source does not stop the reading from turning old`() =
        runTest {
            val phone = Phone(this)
            phone.serveReading()
            phone.open()
            phone.source.answer = {
                delay(Long.MAX_VALUE)
                error("unreachable")
            }
            phone.advance(minutes(10) + seconds(1))
            assertIs<Screen.NoReading>(phone.monitor.screen.value)
        }

    @Test
    fun `the source is read when the phone is online again`() =
        runTest {
            val phone = Phone(this)
            phone.online.value = false
            phone.source.answer = { SourceResult.Failed(SourceFailure.OFFLINE) }
            phone.open()
            phone.advance(minutes(1))
            phone.serveReading()
            phone.online.value = true
            runCurrent()
            assertIs<Screen.Current>(phone.monitor.screen.value)
        }

    @Test
    fun `a failed login is not tried again without the person`() =
        runTest {
            val phone = Phone(this)
            phone.source.answer = { SourceResult.Failed(SourceFailure.LOGIN_FAILED) }
            phone.open()
            assertEquals(NoReadingCause.LOGIN_FAILED, phone.cause())
            phone.advance(minutes(60))
            assertEquals(1, phone.source.calls)
        }

    @Test
    fun `other failures are tried again and a new reading ends the state`() =
        runTest {
            for (failure in listOf(SourceFailure.BUSY, SourceFailure.SOURCE_PROBLEM, SourceFailure.UNKNOWN)) {
                val phone = Phone(this)
                phone.source.answer = { SourceResult.Failed(failure) }
                phone.open()
                assertEquals(failure.name, phone.cause().name)
                phone.advance(minutes(4))
                phone.serveReading()
                phone.advance(minutes(1))
                assertIs<Screen.Current>(phone.monitor.screen.value)
            }
        }

    @Test
    fun `a sample from the future is kept but never shown`() =
        runTest {
            val phone = Phone(this)
            phone.serveReading(-minutes(5) - seconds(1))
            phone.open()
            assertEquals(NoReadingCause.CLOCK_WRONG, phone.cause())
            assertEquals(
                QuarantineReason.TIME_IN_FUTURE,
                phone.store.quarantined
                    .single()
                    .reason,
            )
            assertEquals(
                emptyList(),
                phone.store.observations.values
                    .toList(),
            )
        }

    @Test
    fun `a sample from the future stays suspect when the app starts again offline`() =
        runTest {
            val phone = Phone(this)
            phone.source.answer = {
                SourceResult.Samples(listOf(sample(minutes(1)), sample(-minutes(6))))
            }
            phone.open()
            assertEquals(NoReadingCause.CLOCK_WRONG, phone.cause())

            phone.online.value = false
            phone.source.answer = { SourceResult.Failed(SourceFailure.OFFLINE) }
            val restarted = phone.newMonitor()
            restarted.refresh()
            assertEquals(NoReadingCause.CLOCK_WRONG, assertIs<Screen.NoReading>(restarted.screen.value).cause)
        }

    @Test
    fun `a clock that is set back never makes an old reading current`() =
        runTest {
            val phone = Phone(this)
            phone.serveReading()
            phone.open()
            phone.advance(minutes(30))
            phone.wallShift = -minutes(28)
            phone.advance(minutes(10))
            assertEquals(NoReadingCause.CLOCK_WRONG, phone.cause())
        }

    @Test
    fun `a new reading that fits the corrected clock ends the clock state`() =
        runTest {
            val phone = Phone(this)
            phone.wallShift = Duration.ofHours(2)
            phone.serveReading()
            phone.open()
            phone.wallShift = Duration.ZERO
            phone.advance(minutes(1))
            assertEquals(NoReadingCause.CLOCK_WRONG, phone.cause())
            phone.advance(minutes(3))
            phone.serveReading()
            phone.advance(minutes(1))
            assertIs<Screen.Current>(phone.monitor.screen.value)
        }

    @Test
    fun `two sources with the same samples give the same screen, each with its own origin`() =
        runTest {
            val screens =
                listOf(SourceId("one"), SourceId("two")).map { id ->
                    val phone = Phone(this)
                    val source = ScriptedSource(id).apply { answer = { SourceResult.Samples(listOf(sample(minutes(2)))) } }
                    val monitor = phone.newMonitor(source)
                    monitor.refresh()
                    assertIs<Screen.Current>(monitor.screen.value)
                }
            assertEquals(listOf("one", "two"), screens.map { it.reading.source.value })
            assertEquals(1, screens.map { Triple(it.reading.sampleTime, it.reading.glucose, it.reading.trend) }.toSet().size)
            assertEquals(1, screens.map { it.age }.toSet().size)
        }
}
