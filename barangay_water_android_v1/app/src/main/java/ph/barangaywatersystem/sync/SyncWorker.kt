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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ph.barangaywatersystem.data.AppDatabase
import ph.barangaywatersystem.data.SessionStore
import ph.barangaywatersystem.network.ApiClient
import ph.barangaywatersystem.network.ApiConfiguration
import ph.barangaywatersystem.network.ReadingApi
import ph.barangaywatersystem.network.ReadingSubmission
import ph.barangaywatersystem.network.SyncBatch
import retrofit2.HttpException
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Sends pending outbox rows with the signed-in staff token. Each row is updated
 * only after a matching server result is received. Unrecognized/missing results
 * remain retryable; conflicts and rejections are retained for review.
 */
class SyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val baseUrl = ApiConfiguration.BASE_URL
        if (baseUrl.isBlank()) return@withContext Result.failure()
        val session = SessionStore(applicationContext)
        val token = session.accessToken() ?: return@withContext Result.failure()
        val dao = AppDatabase.get(applicationContext).readingDao()
        val pending = dao.pendingBatch()
        if (pending.isEmpty()) return@withContext Result.success()

        val api = try {
            ApiClient.create(baseUrl).create(ReadingApi::class.java)
        } catch (_: Exception) {
            return@withContext Result.failure()
        }

        return@withContext try {
            val response = api.sync(
                "Bearer $token",
                SyncBatch(
                    submissions = pending.map { row ->
                        ReadingSubmission(
                            client_submission_id = row.clientSubmissionId,
                            consumer_id = row.consumerId,
                            billing_period_id = row.billingPeriodId,
                            previous_reading = row.previousReading,
                            current_reading = row.currentReading,
                            device_captured_at = row.deviceCapturedAt,
                            device_key = row.deviceKey,
                            device_name = row.deviceName,
                            comment = row.comment
                        )
                    }
                )
            )
            val resultsById = response.results.associateBy { it.client_submission_id }
            var unresolved = false
            pending.forEach { row ->
                val result = resultsById[row.clientSubmissionId]
                if (result == null) {
                    unresolved = true
                } else {
                    when (result.status.uppercase()) {
                        "SYNCED", "ALREADY_SYNCED" ->
                            dao.updateSync(row.clientSubmissionId, "SYNCED", result.reading_id, null)
                        "DUPLICATE_REVIEW" ->
                            dao.updateSyncStatus(row.clientSubmissionId, "DUPLICATE_REVIEW", result.reason ?: "Server flagged this reading for review.")
                        "REJECTED" -> {
                            val reason = result.reason ?: "Server rejected this reading."
                            if (reason.contains("device is not authorized", ignoreCase = true)) {
                                dao.updateSyncStatus(row.clientSubmissionId, "WAITING_DEVICE_APPROVAL", reason)
                            } else {
                                dao.updateSyncStatus(row.clientSubmissionId, "REJECTED", reason)
                            }
                        }
                        else -> unresolved = true
                    }
                }
            }
            if (unresolved) Result.retry() else Result.success()
        } catch (e: HttpException) {
            if (e.code() == 401 || e.code() == 403) Result.failure() else Result.retry()
        } catch (_: IOException) {
            Result.retry()
        } catch (_: Exception) {
            Result.retry()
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
