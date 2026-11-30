package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.GET
import retrofit2.http.Query

data class EnrollReadingDeviceRequest(
    val p_association_id: String,
    val p_device_key: String,
    val p_device_name: String
)

data class SupabaseReaderDevice(
    val id: String,val association_id: String,val user_id: String,val reader_name: String?,
    val device_name: String,val status: String,val created_at: String,
    val authorized_at: String?,val authorized_by_user_id: String?
)

data class ReviewReadingDeviceRequest(
    val p_device_id: String,
    val p_approve: Boolean,
    val p_note: String? = null
)

/** Device enrollment and approval RPCs; the database checks reader/admin permissions. */
interface SupabaseDeviceEnrollmentApi {
    @GET("rest/v1/association_reading_devices")
    suspend fun listDevices(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,association_id,user_id,reader_name,device_name,status,created_at,authorized_at,authorized_by_user_id",
        @Query("association_id") associationFilter: String,
        @Query("order") order: String = "created_at.desc"
    ): List<SupabaseReaderDevice>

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
