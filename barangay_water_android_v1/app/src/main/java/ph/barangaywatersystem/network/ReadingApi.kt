package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

data class SyncBatch(
    val submissions: List<ReadingSubmission>,
    val corrections: List<Any> = emptyList()
)

data class OfflineEditSubmission(
    val client_correction_id: String,
    val new_value: String,
    val reason: String,
    val device_captured_at: String
)

data class ReadingSubmission(
    val client_submission_id: String,
    val consumer_id: String,
    val billing_period_id: String,
    val previous_reading: String,
    val current_reading: String,
    val device_captured_at: String,
    val device_key: String,
    val device_name: String,
    val photo_reference: String? = null,
    val photo_image_base64: String? = null,
    val photo_content_type: String? = null,
    val comment: String? = null,
    val initial_current_reading: String? = null,
    val local_edits: List<OfflineEditSubmission> = emptyList()
)

data class SyncItemResult(
    val client_submission_id: String,
    val status: String,
    val reading_id: String? = null,
    val reason: String? = null
)

data class SyncBatchResponse(val results: List<SyncItemResult>)

interface ReadingApi {
    @POST("api/v1/meter-readings/sync")
    suspend fun sync(
        @Header("Authorization") bearer: String,
        @Body batch: SyncBatch
    ): SyncBatchResponse
}
