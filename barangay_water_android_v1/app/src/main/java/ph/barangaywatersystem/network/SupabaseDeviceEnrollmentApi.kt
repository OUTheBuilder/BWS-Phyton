package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

data class EnrollReadingDeviceRequest(
    val p_association_id: String,
    val p_device_key: String,
    val p_device_name: String
)

data class ReviewReadingDeviceRequest(
    val p_device_id: String,
    val p_approve: Boolean,
    val p_note: String? = null
)

/** Device enrollment and approval RPCs; the database checks reader/admin permissions. */
interface SupabaseDeviceEnrollmentApi {
    @POST("rest/v1/rpc/request_reading_device_enrollment")
    suspend fun requestEnrollment(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: EnrollReadingDeviceRequest
    ): String

    @POST("rest/v1/rpc/review_reading_device")
    suspend fun reviewDevice(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: ReviewReadingDeviceRequest
    ): Map<String, Any?>
}
