package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

data class SupabaseConsumerApplication(
    val id: String,
    val association_id: String,
    val first_name: String,
    val middle_name: String?,
    val last_name: String,
    val address: String,
    val sitio_purok: String?,
    val contact_number: String?,
    val messenger_account: String?,
    val selfie_storage_path: String,
    val submitted_at: String
)

data class ReviewConsumerApplicationRequest(
    val p_association_id: String,
    val p_application_id: String,
    val p_decision: String,
    val p_account_number: String? = null,
    val p_review_note: String? = null
)

data class ReviewConsumerApplicationResult(
    val application_id: String,
    val status: String,
    val consumer_id: String?,
    val account_number: String?
)

interface SupabaseConsumerApplicationsApi {
    @GET("rest/v1/association_pending_consumer_applications")
    suspend fun pendingApplications(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,association_id,first_name,middle_name,last_name,address,sitio_purok,contact_number,messenger_account,selfie_storage_path,submitted_at",
        @Query("association_id") associationFilter: String,
        @Query("order") order: String = "submitted_at.asc",
        @Query("limit") limit: Int = 100
    ): List<SupabaseConsumerApplication>

    @POST("rest/v1/rpc/review_consumer_application")
    suspend fun reviewApplication(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: ReviewConsumerApplicationRequest
    ): ReviewConsumerApplicationResult
}
