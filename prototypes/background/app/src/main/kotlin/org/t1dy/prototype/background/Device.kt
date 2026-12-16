package org.t1dy.prototype.background

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings

/** Reads the device state that the record needs for each attempt. */
object Device {
    fun state(context: Context): DeviceState {
        val power = context.getSystemService(PowerManager::class.java)
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        return DeviceState(
            elapsedMs = SystemClock.elapsedRealtime(),
            idle = power.isDeviceIdleMode,
            lightIdle = power.isDeviceLightIdleMode,
            interactive = power.isInteractive,
            batteryPercent = if (level < 0 || scale <= 0) -1 else level * 100 / scale,
            plugged = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0,
            bootCount = bootCount(context),
            network = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
        )
    }

    fun bootCount(context: Context): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)

    /** The permissions and exemptions that decide each strategy's behavior. */
    fun permissions(context: Context): Map<String, Boolean> {
        val notifications = context.getSystemService(NotificationManager::class.java)
        return mapOf(
            "notifications" to notifications.areNotificationsEnabled(),
            "exactAlarms" to context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms(),
            "batteryOptimizationIgnored" to
                context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
            "notificationPolicyAccess" to notifications.isNotificationPolicyAccessGranted,
            "fullScreenIntent" to notifications.canUseFullScreenIntent(),
        )
    }
}
