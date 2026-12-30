package org.t1dy.core

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.Instant
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toKotlinDuration

/**
 * Reads the source while the app is open and says what the main screen shows.
 * Not thread-safe: call it from one thread. The source and the store switch threads themselves.
 */
public class ReadingMonitor(
    private val source: GlucoseSource,
    private val store: ObservationStore,
    private val clock: PhoneClock,
    private val online: StateFlow<Boolean>,
) {
    private val mutableScreen = MutableStateFlow<Screen>(Screen.Loading(clock.read().wall, emptyList()))
    public val screen: StateFlow<Screen> = mutableScreen.asStateFlow()

    private val oneAtATime = Mutex()
    private val answers = Channel<Unit>(Channel.CONFLATED)
    private var loaded = false
    private var evidence = ClockEvidence.NONE
    private var newest: Observation? = null
    private var recent = emptyList<Observation>()
    private var lastResult: LastResult? = null

    /** Reads what is stored on the phone, so that the screen can show it before the source answers. */
    public suspend fun load(): Unit =
        oneAtATime.withLock {
            loadOnce()
            evaluate()
        }

    /** Runs while the app is visible: reads the source now, every [INTERVAL] and after the phone is online again. */
    public suspend fun watch(): Unit =
        coroutineScope {
            // What the source said before the app was hidden says nothing about now.
            lastResult = null
            launch {
                while (true) {
                    evaluate()
                    // An answer can bring a reading that stops being current sooner.
                    withTimeoutOrNull(untilNextChange()) { answers.receive() }
                }
            }
            while (true) {
                val wasOnline = online.value
                // A person must log in again first. More tries could lock the account.
                if (!loginFailed()) refresh()
                if (wasOnline || !online.value) waitForNextTry()
            }
        }

    /** Reads the source once, now. */
    public suspend fun refresh(): Unit =
        oneAtATime.withLock {
            loadOnce()
            evaluate()
            lastResult =
                when (val result = source.latest(ScreenRules.HISTORY)) {
                    is SourceResult.Failed -> {
                        LastResult.Failed(result.failure)
                    }

                    is SourceResult.Samples -> {
                        // Hiding the app must not leave the memory and the store with different facts.
                        withContext(NonCancellable) { keep(result) }
                    }
                }
            evaluate()
            answers.trySend(Unit)
        }

    /** Decides the screen again for the time now, without the source. */
    public fun evaluate() {
        val observations = (recent + listOfNotNull(newest)).distinct()
        mutableScreen.value = ScreenRules.screen(ScreenInputs(clock.read(), evidence, observations, lastResult, online.value))
    }

    /** The next second, or earlier when the reading stops being current before that. */
    private fun untilNextChange(): kotlin.time.Duration {
        val age = (screen.value as? Screen.Current)?.age ?: return TICK
        val justOld = Freshness.CURRENT_LIMIT - age + Duration.ofMillis(1)
        return minOf(TICK, justOld.toKotlinDuration())
    }

    private fun loginFailed() = lastResult == LastResult.Failed(SourceFailure.LOGIN_FAILED)

    private suspend fun waitForNextTry() {
        withTimeoutOrNull(INTERVAL.toKotlinDuration()) { online.drop(1).first { it } }
    }

    private suspend fun loadOnce() {
        if (loaded) return
        evidence = store.clockEvidence()
        readStore()
        loaded = true
    }

    private suspend fun readStore() {
        newest = store.newest()
        val now = ClockCheck.latestPossible(evidence.reference, clock.read())
        recent = store.since(now - ScreenRules.HISTORY)
    }

    private suspend fun keep(answer: SourceResult.Samples): LastResult {
        val now = clock.read()
        val intake = Intake.of(source.id, answer.samples, now.wall)
        val newEvidence = judgeClock(intake, now, answer.answeredAt)
        // The evidence comes first: if T1Dy stops here, no reading is trusted too much.
        store.saveClockEvidence(newEvidence)
        store.add(intake, now.wall)
        evidence = newEvidence
        readStore()
        return LastResult.Answered(timeMissing = intake.quarantined.any { it.reason == QuarantineReason.TIME_MISSING })
    }

    private fun judgeClock(
        intake: Intake,
        now: ClockReading,
        serverTime: Instant?,
    ): ClockEvidence {
        val fromFuture = intake.quarantined.any { it.reason == QuarantineReason.TIME_IN_FUTURE }
        val slow = serverTime != null && Freshness.isTooFarAhead(serverTime, now.wall)
        val nothingNew = intake.accepted.isEmpty() && serverTime == null
        val futureSample = fromFuture || slow || (nothingNew && evidence.futureSample)
        val time = if (futureSample) null else trustedTime(intake, now, serverTime)
        return ClockEvidence(if (time == null) evidence.reference else now.copy(wall = time), futureSample)
    }

    /**
     * The time that the next ages count from, or null when nothing confirms the phone clock.
     * It never runs backwards, or an old reading could become current again. The one exception is
     * a time that was ahead before: then the server, or a new reading, shows that the clock is right now.
     */
    private fun trustedTime(
        intake: Intake,
        now: ClockReading,
        serverTime: Instant?,
    ): Instant? {
        val reference = evidence.reference
        val known = ClockCheck.latestPossible(reference, now)
        val sameBoot = reference == null || reference.bootCount == now.bootCount
        val inOrder = !ClockCheck.wentBack(reference, now)
        return when {
            serverTime != null && known > serverTime + LONGEST_ANSWER -> maxOf(now.wall, serverTime)
            inOrder && (sameBoot || serverTime != null) -> known
            serverTime == null && hasNewCurrentReading(intake, now.wall) -> now.wall
            else -> null
        }
    }

    private fun hasNewCurrentReading(
        intake: Intake,
        now: Instant,
    ): Boolean {
        val time = intake.accepted.maxOfOrNull { it.sampleTime } ?: return false
        val known = newest?.sampleTime
        return Freshness.isCurrent(time, now) && (known == null || time > known)
    }

    public companion object {
        public val INTERVAL: Duration = Duration.ofMinutes(5)

        /** An answer older than this counts as no answer, so the server time is at most this old. */
        private val LONGEST_ANSWER: Duration = Duration.ofSeconds(30)

        /** How late the age can be on the screen. */
        private val TICK = 1.seconds
    }
}
