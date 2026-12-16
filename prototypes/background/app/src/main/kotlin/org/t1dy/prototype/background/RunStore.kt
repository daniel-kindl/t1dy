package org.t1dy.prototype.background

import android.content.Context

/** The active run. It survives a reboot, so each strategy can resume without user action. */
data class RunConfig(
    /** The start time; each wake carries it, so a wake of an earlier run is ignored. */
    val runId: Long,
    val strategy: Strategy,
    val schedule: Schedule,
    val source: String,
    val url: String,
    val lastSlot: Long,
)

object RunStore {
    private const val NAME = "run"
    private val lock = Any()

    fun load(context: Context): RunConfig? = synchronized(lock) {
        val prefs = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        val strategy = prefs.getString("strategy", null) ?: return null
        RunConfig(
            runId = prefs.getLong("runId", 0),
            strategy = Strategy.valueOf(strategy),
            schedule = Schedule(prefs.getLong("startMs", 0), prefs.getLong("intervalMs", 0)),
            source = prefs.getString("source", "local")!!,
            url = prefs.getString("url", "")!!,
            lastSlot = prefs.getLong("lastSlot", -1),
        )
    }

    fun save(context: Context, config: RunConfig) = synchronized(lock) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit()
            .putLong("runId", config.runId)
            .putString("strategy", config.strategy.name)
            .putLong("startMs", config.schedule.startMs)
            .putLong("intervalMs", config.schedule.intervalMs)
            .putString("source", config.source)
            .putString("url", config.url)
            .putLong("lastSlot", config.lastSlot)
            .commit()
    }

    /** Claims [slot] of run [runId] for an attempt. Null for another run, or when it or a later slot was attempted. */
    fun claim(context: Context, runId: Long, slot: Long): RunConfig? = synchronized(lock) {
        val config = load(context) ?: return null
        if (runId != config.runId || slot <= config.lastSlot) return null
        config.copy(lastSlot = slot).also { save(context, it) }
    }

    fun clear(context: Context) = synchronized(lock) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().clear().commit()
    }
}
