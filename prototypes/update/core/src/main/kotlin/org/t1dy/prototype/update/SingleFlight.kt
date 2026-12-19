package org.t1dy.prototype.update

import java.util.concurrent.atomic.AtomicBoolean

/** Runs at most one block at a time; a call while one runs is refused, not queued. */
class SingleFlight {
    private val running = AtomicBoolean(false)

    /** False when another block is running; the block then does not run. */
    fun tryRun(block: () -> Unit): Boolean {
        if (!running.compareAndSet(false, true)) return false
        try {
            block()
        } finally {
            running.set(false)
        }
        return true
    }
}
