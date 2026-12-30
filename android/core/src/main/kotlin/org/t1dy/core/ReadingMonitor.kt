package org.t1dy.core

import java.time.Duration
import kotlinx.coroutines.flow.StateFlow

/** Reads the source while the app is open and says what the main screen shows. */
public class ReadingMonitor(
    private val source: GlucoseSource,
    private val store: ObservationStore,
    private val clock: PhoneClock,
    private val online: StateFlow<Boolean>,
) {
    public val screen: StateFlow<Screen> get() = TODO()

    /** Reads what is stored on the phone, so that the screen can show it before the source answers. */
    public suspend fun load(): Unit = TODO()

    /** Runs while the app is visible: reads the source now, every [INTERVAL] and after the phone is online again. */
    public suspend fun watch(): Unit = TODO()

    /** Reads the source once, now. */
    public suspend fun refresh(): Unit = TODO()

    /** Decides the screen again for the time now, without the source. */
    public fun evaluate(): Unit = TODO()

    public companion object {
        public val INTERVAL: Duration = Duration.ofMinutes(5)
    }
}
