package org.t1dy.app

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.t1dy.app.ui.MainPage
import org.t1dy.app.ui.SettingsPage
import org.t1dy.app.ui.T1DyTheme
import org.t1dy.core.ClockEvidence
import org.t1dy.core.ClockReading
import org.t1dy.core.GlucoseSource
import org.t1dy.core.GlucoseUnit
import org.t1dy.core.Intake
import org.t1dy.core.MilligramsPerDeciliter
import org.t1dy.core.Observation
import org.t1dy.core.ObservationStore
import org.t1dy.core.ReadingMonitor
import org.t1dy.core.SourceFailure
import org.t1dy.core.SourceId
import org.t1dy.core.SourceResult
import org.t1dy.core.SourceSample
import org.t1dy.core.Trend
import java.time.Duration
import java.time.Instant
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

/** What the source of [InjectedStateActivity] does. Each state is an extra named "state". */
private enum class Injected(
    val failure: SourceFailure? = null,
    val minutesOld: Long = 2,
    val newest: Int = 115,
    val trend: Trend = Trend.FORTY_FIVE_DOWN,
    val online: Boolean = true,
) {
    IN_RANGE,
    HIGH(newest = 251, trend = Trend.DOUBLE_UP),
    LOW(newest = 61, trend = Trend.SINGLE_DOWN),
    GAP,
    OFFLINE_CURRENT(SourceFailure.OFFLINE, minutesOld = 7, online = false),
    LOADING,
    OFFLINE(SourceFailure.OFFLINE, minutesOld = 14, online = false),
    LOGIN_FAILED(SourceFailure.LOGIN_FAILED, minutesOld = 32),
    BUSY(SourceFailure.BUSY, minutesOld = 14),
    SOURCE_PROBLEM(SourceFailure.SOURCE_PROBLEM, minutesOld = 14),
    UNKNOWN(SourceFailure.UNKNOWN, minutesOld = 14),
    CLOCK_WRONG(minutesOld = -6),
    NEVER,
}

/** Debug build only: made-up answers of a source, shown by the real monitor and the real page. */
class InjectedStateActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val injected = Injected.valueOf(intent.getStringExtra("state") ?: Injected.IN_RANGE.name)
        val firstUnit = GlucoseUnit.valueOf(intent.getStringExtra("unit") ?: GlucoseUnit.MMOL_PER_LITER.name)
        val clock = { ClockReading(Instant.now(), Duration.ofMillis(SystemClock.elapsedRealtime()), 1) }
        val monitor =
            ReadingMonitor(InjectedSource(injected), MemoryStore(injected, clock()), clock, MutableStateFlow(injected.online))
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { monitor.watch() } }
        setContent {
            val screen by monitor.screen.collectAsStateWithLifecycle()
            var unit by rememberSaveable { mutableStateOf(firstUnit) }
            var inSettings by rememberSaveable { mutableStateOf(false) }
            T1DyTheme {
                if (inSettings) {
                    SettingsPage("someone@example.com", unit, BuildConfig.VERSION_NAME, { unit = it }, {}, { inSettings = false })
                } else {
                    MainPage(screen, unit, { inSettings = true }, {}, {}, {})
                }
            }
        }
    }
}

private val SOURCE = SourceId("injected")

/** 3 hours of made-up samples that end [Injected.minutesOld] ago with [Injected.newest]. */
private fun samples(injected: Injected): List<SourceSample> {
    val newest = Instant.now() - Duration.ofMinutes(injected.minutesOld)
    return (0..36)
        .filterNot { injected == Injected.GAP && it in 9..17 }
        .map { index ->
            val wave = 120 + 40 * cos(index * PI / 12)
            val near = (1 - index / 8.0).coerceAtLeast(0.0)
            val value = (injected.newest * near + wave * (1 - near)).roundToInt()
            SourceSample(newest - Duration.ofMinutes(index * 5L), MilligramsPerDeciliter(value), injected.trend)
        }
}

private class InjectedSource(
    private val injected: Injected,
) : GlucoseSource {
    override val id = SOURCE

    override suspend fun latest(window: Duration): SourceResult =
        when {
            injected == Injected.LOADING -> awaitCancellation()
            injected == Injected.NEVER -> SourceResult.Samples(emptyList())
            injected.failure != null -> SourceResult.Failed(injected.failure)
            else -> SourceResult.Samples(samples(injected))
        }
}

/** Has the earlier readings when the source gives none. */
private class MemoryStore(
    injected: Injected,
    now: ClockReading,
) : ObservationStore {
    private val readings = mutableMapOf<Instant, Observation>()
    private var evidence = ClockEvidence(now, futureSample = false)

    init {
        if (injected.failure != null) keep(Intake.of(SOURCE, samples(injected), Instant.now()))
    }

    private fun keep(intake: Intake) = intake.accepted.forEach { readings.putIfAbsent(it.sampleTime, it) }

    override suspend fun add(
        intake: Intake,
        receivedAt: Instant,
    ) = keep(intake)

    override suspend fun newest() = readings.values.maxByOrNull { it.sampleTime }

    override suspend fun since(start: Instant) = readings.values.filter { it.sampleTime >= start }.sortedBy { it.sampleTime }

    override suspend fun clockEvidence() = evidence

    override suspend fun saveClockEvidence(evidence: ClockEvidence) {
        this.evidence = evidence
    }
}
