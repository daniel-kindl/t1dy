package org.t1dy.prototype.background

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

/** The WorkManager strategy: one worker per slot; WorkManager holds the wake lock while it runs. */
class FetchWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result {
        Runs.attempt(applicationContext, inputData.getLong(Runs.EXTRA_RUN, -1), inputData.getLong(Runs.EXTRA_SLOT, -1))
        return Result.success()
    }
}
