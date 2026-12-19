package org.t1dy.prototype.update

import android.content.Context
import org.t1dy.prototype.update.data.AppData
import org.t1dy.prototype.update.data.Migration
import org.t1dy.prototype.update.data.Outcome

/** Migrates the data to this build's schema once, and logs the outcome. */
object Startup {
    private val lock = Any()

    fun run(context: Context, trigger: String): Outcome =
        synchronized(lock) {
            val data = AppData(context.filesDir)
            val outcome = Migration.run(data, BuildConfig.SCHEMA)
            if (outcome !is Outcome.Current) {
                data.event("migration", "trigger" to trigger, "versionCode" to BuildConfig.VERSION_CODE, "outcome" to outcome)
            }
            outcome
        }
}
