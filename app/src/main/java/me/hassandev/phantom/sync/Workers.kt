package me.hassandev.phantom.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import me.hassandev.phantom.container

private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

/** Sends the edit queue as soon as there's a connection, even if the app has been closed. */
class SendEditsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when (applicationContext.container.sheetSync.sendEdits()) {
        SyncResult.Retry -> Result.retry()
        // Blocked edits go out with the first sync after the user signs in or fixes the sheet.
        SyncResult.Ok, SyncResult.Blocked -> Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val work = OneTimeWorkRequestBuilder<SendEditsWorker>()
                .setConstraints(online)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            // Appended, not kept: an edit made just as a run finishes still gets its own.
            WorkManager.getInstance(context).enqueueUniqueWork("send-edits", ExistingWorkPolicy.APPEND_OR_REPLACE, work)
        }
    }
}

/** Keeps the phone's copy of the sheet fresh in the background. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = applicationContext.container
        val report = container.sheetSync.sync()
        container.newItems.afterSync(report)
        return if (report.result == SyncResult.Retry) Result.retry() else Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val work = PeriodicWorkRequestBuilder<SyncWorker>(3, TimeUnit.HOURS).setConstraints(online).build()
            // Update, not keep: installed copies should follow a change made here. It doesn't restart the clock.
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("sync", ExistingPeriodicWorkPolicy.UPDATE, work)
        }
    }
}
