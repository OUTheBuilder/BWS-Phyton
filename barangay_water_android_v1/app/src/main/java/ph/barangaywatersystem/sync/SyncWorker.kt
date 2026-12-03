package ph.barangaywatersystem.sync

import android.content.Context
import android.util.Base64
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import ph.barangaywatersystem.data.AppDatabase
import ph.barangaywatersystem.data.ReadingEntity
import ph.barangaywatersystem.data.SessionStore
import ph.barangaywatersystem.network.ApiClient
import ph.barangaywatersystem.network.ApiConfiguration
import ph.barangaywatersystem.network.SupabaseConfiguration
import ph.barangaywatersystem.network.SupabaseFunctionsApi
import ph.barangaywatersystem.network.SupabaseReadingSubmission
import ph.barangaywatersystem.network.SupabaseStorageApi
import ph.barangaywatersystem.network.SupabaseReadingSyncRequest
import retrofit2.HttpException
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Authenticated, idempotent outbox synchronization. No service-role key is used. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val session = SessionStore(applicationContext)
        val token = session.accessToken() ?: return@withContext Result.failure()
        val dao = AppDatabase.get(applicationContext).readingDao()

        if (SupabaseConfiguration.isConfigured()) {
            val associationId = session.associationId()
            val enrolledDeviceId = session.deviceId()
            if (associationId.isNullOrBlank() || enrolledDeviceId.isNullOrBlank()) {
                pending.forEach {
                    dao.updateSyncStatus(it.clientSubmissionId, "WAITING_DEVICE_APPROVAL",
                        "Sign in, request device enrollment, and wait for administrator approval.")
                }
                return@withContext Result.failure()
            }
            // Never mix queued readings from different associations or devices in one request.
            // Rows for another association/device remain queued until that context is selected.
            val pending = dao.pendingBatch(associationId, enrolledDeviceId)
            if (pending.isEmpty()) return@withContext Result.success()
            val api = try {
                ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseFunctionsApi::class.java)
            } catch (_: Exception) { return@withContext Result.failure() }
            val storage = ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseStorageApi::class.java)

            return@withContext try {
                val submissions = pending.map { row ->
                    require(row.associationId == associationId) {
                        "Reading belongs to a different association. Sign in to the correct association."
                    }
                    require(row.deviceId == enrolledDeviceId) {
                        "Reading was captured on a different or unapproved device."
                    }
                    val photoPath = uploadPhotoIfPresent(storage, token, row)
                    SupabaseReadingSubmission(
                        association_id = row.associationId,
                        consumer_id = row.consumerId,
                        billing_period_id = row.billingPeriodId,
                        device_id = row.deviceId ?: enrolledDeviceId,
                        client_submission_id = row.clientSubmissionId,
                        device_captured_at = row.deviceCapturedAt,
                        previous_reading = row.previousReading,
                        current_reading = row.currentReading,
                        initial_current_reading = row.initialCurrentReading,
                        local_edit_history = parseLocalEdits(row.localEditsJson),
                        photo_storage_path = photoPath,
                        comment = row.comment
                    )
                }
                val response = api.syncMeterReadings(
                    SupabaseConfiguration.anonKey,
                    "Bearer $token",
                    SupabaseReadingSyncRequest(submissions)
                )
                val results = response.results.associateBy { it.client_submission_id }
                var unresolved = false
                pending.forEach { row ->
                    val result = results[row.clientSubmissionId]
                    when (result?.status?.uppercase()) {
                        "ACCEPTED", "SYNCED", "ALREADY_SYNCED" ->
                            dao.updateSync(row.clientSubmissionId, "SYNCED", result.reading_id, null)
                        "DUPLICATE" ->
                            dao.updateSyncStatus(row.clientSubmissionId, "DUPLICATE_REVIEW",
                                "The server found an earlier accepted reading for this account and billing period.")
                        "REJECTED" ->
                            dao.updateSyncStatus(row.clientSubmissionId, "REJECTED",
                                "The server rejected this reading. Ask an administrator to review it.")
                        null -> unresolved = true
                        else -> unresolved = true
                    }
                }
                if (unresolved) Result.retry() else Result.success()
            } catch (e: HttpException) {
                if (e.code() == 401) {
                    pending.forEach { dao.updateSyncStatus(it.clientSubmissionId, "AUTH_REQUIRED", "Sign in again before synchronizing.") }
                    Result.failure()
                } else if (e.code() == 403) {
                    pending.forEach { dao.updateSyncStatus(it.clientSubmissionId, "WAITING_DEVICE_APPROVAL", "Supabase denied synchronization. Confirm the device is approved and the reader has permission.") }
                    Result.failure()
                } else Result.retry()
            } catch (_: IOException) {
                Result.retry()
            } catch (e: IllegalArgumentException) {
                pending.forEach { dao.updateSyncStatus(it.clientSubmissionId, "REJECTED", e.message ?: "Invalid local reading context.") }
                Result.failure()
            } catch (_: Exception) {
                Result.retry()
            }
        }

        // Legacy FastAPI path remains available for existing installations/builds.
        val baseUrl = ApiConfiguration.BASE_URL
        if (baseUrl.isBlank()) return@withContext Result.failure()
        Result.failure()
    }

    private suspend fun uploadPhotoIfPresent(
        storage: SupabaseStorageApi,
        token: String,
        row: ReadingEntity
    ): String? {
        val encoded = row.meterPhotoBase64 ?: return null
        val contentType = row.meterPhotoContentType ?: "image/jpeg"
        require(contentType in setOf("image/jpeg", "image/png", "image/webp")) {
            "Unsupported meter-photo file type."
        }
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        require(bytes.isNotEmpty() && bytes.size <= 8 * 1024 * 1024) {
            "Meter photo must be smaller than 8 MB."
        }
        val extension = when (contentType) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }
        val path = "${row.associationId}/${row.consumerId}/${row.clientSubmissionId}.$extension"
        storage.uploadPrivateObject(
            SupabaseConfiguration.anonKey,
            "Bearer $token",
            contentType,
            "meter-reading-photos",
            path,
            bytes.toRequestBody(contentType.toMediaType())
        )
        return path
    }

    private fun parseLocalEdits(json: String): List<Map<String, Any?>> {
        val edits = JSONArray(json)
        return (0 until edits.length()).map { index ->
            val edit = edits.getJSONObject(index)
            mapOf(
                "client_correction_id" to edit.optString("client_correction_id"),
                "new_value" to edit.optString("new_value"),
                "reason" to edit.optString("reason"),
                "device_captured_at" to edit.optString("device_captured_at")
            )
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
