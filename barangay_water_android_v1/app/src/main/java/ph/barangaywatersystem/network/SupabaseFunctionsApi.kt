package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

data class SupabaseReadingSyncRequest(val submissions: List<SupabaseReadingSubmission>)

data class SupabaseReadingSubmission(
    val association_id: String,
    val consumer_id: String,
    val billing_period_id: String,
    val device_id: String,
    val client_submission_id: String,
    val device_captured_at: String,
    val previous_reading: String,
    val current_reading: String,
    val initial_current_reading: String? = null,
    val local_edit_history: List<Map<String, Any?>> = emptyList(),
    val photo_storage_path: String? = null,
    val comment: String? = null
)

data class SupabaseReadingSyncResult(val processed: Int, val results: List<SupabaseReadingSyncItem>)

data class SupabaseReadingSyncItem(
    val client_submission_id: String,
    val submission_id: String?,
    val reading_id: String?,
    val status: String,
    val duplicate_request: Boolean
)

/** Calls the Supabase Edge Function using the user's JWT, never a service-role key. */
interface SupabaseFunctionsApi {
    @POST("functions/v1/sync-meter-readings")
    suspend fun syncMeterReadings(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: SupabaseReadingSyncRequest
    ): SupabaseReadingSyncResult
}
