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
import org.json.JSONArray
import ph.barangaywatersystem.data.AppDatabase
import ph.barangaywatersystem.data.ReadingEntity
import ph.barangaywatersystem.data.SessionStore
import ph.barangaywatersystem.network.ApiClient
import ph.barangaywatersystem.network.ApiConfiguration
import ph.barangaywatersystem.network.OfflineEditSubmission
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
            val submissions = pending.map { row -> row.toSubmission() }
            val response = api.sync(
                "Bearer $token",
                SyncBatch(submissions = submissions)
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

    private fun ReadingEntity.toSubmission(): ReadingSubmission {
        val edits = JSONArray(localEditsJson)
        val localEdits = (0 until edits.length()).map { index ->
            val edit = edits.getJSONObject(index)
            OfflineEditSubmission(
                client_correction_id = edit.getString("client_correction_id"),
                new_value = edit.getString("new_value"),
                reason = edit.getString("reason"),
                device_captured_at = edit.getString("device_captured_at")
            )
        }
        return ReadingSubmission(
            client_submission_id = clientSubmissionId,
            consumer_id = consumerId,
            billing_period_id = billingPeriodId,
            previous_reading = previousReading,
            current_reading = currentReading,
            device_captured_at = deviceCapturedAt,
            device_key = deviceKey,
            device_name = deviceName,
            photo_image_base64 = meterPhotoBase64,
            photo_content_type = meterPhotoContentType,
            comment = comment,
            initial_current_reading = initialCurrentReading,
            local_edits = localEdits
        )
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
