package ph.barangaywatersystem.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ph.barangaywatersystem.data.AppDatabase
import java.util.concurrent.TimeUnit

/**
 * Scheduling scaffold only. The authenticated transport and response handling
 * must be configured before queued readings can be uploaded.
 *
 * Do not retry indefinitely while transport is absent: leave the outbox rows
 * pending and fail this work item. A later explicit enqueue can try again.
 */
class SyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val pending = AppDatabase.get(applicationContext).readingDao().pendingBatch()
        return if (pending.isEmpty()) {
            Result.success()
        } else {
            Result.failure()
        }
    }

    companion object {
        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork("meter-reading-sync", ExistingWorkPolicy.KEEP, request)
        }
    }
}
