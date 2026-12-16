package org.t1dy.prototype.background

/** How the phone wakes up for each fetch slot (see the README). */
enum class Strategy {
    /** A chain of one-time WorkManager requests, one per slot (periodic work has a 15-minute floor). */
    WORK_MANAGER,

    /** A `specialUse` foreground service that waits for each slot with an exact allow-while-idle alarm. */
    FOREGROUND_SERVICE,

    /** `AlarmManager.setAlarmClock` for each slot, without a foreground service. */
    ALARM_CLOCK,
}

/**
 * The fetch slots of a run: slot n is planned at start + n * interval. A
 * strategy always schedules a slot in the future, so a slot that was missed
 * stays missed and the summary counts it.
 */
data class Schedule(val startMs: Long, val intervalMs: Long) {
    init {
        require(intervalMs > 0) { "interval must be positive" }
    }

    fun plannedAt(slot: Long): Long = startMs + slot * intervalMs

    /** The first slot after [afterSlot] whose planned time is later than [nowMs]. */
    fun nextSlot(afterSlot: Long, nowMs: Long): Long {
        val firstFuture = if (nowMs < startMs) 0 else (nowMs - startMs) / intervalMs + 1
        return maxOf(afterSlot + 1, firstFuture)
    }

    /** The number of slots planned in [startMs, endMs). */
    fun slotsUntil(endMs: Long): Long = if (endMs <= startMs) 0 else (endMs - startMs - 1) / intervalMs + 1
}
