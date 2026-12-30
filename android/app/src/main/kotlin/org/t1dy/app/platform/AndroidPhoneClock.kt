package org.t1dy.app.platform

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import java.time.Duration
import java.time.Instant
import org.t1dy.core.ClockReading
import org.t1dy.core.PhoneClock

class AndroidPhoneClock(context: Context) : PhoneClock {
    private val bootCount = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    override fun read() =
        ClockReading(Instant.now(), Duration.ofMillis(SystemClock.elapsedRealtime()), bootCount)
}
