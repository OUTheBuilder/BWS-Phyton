package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

data class SupabasePendingReadingCorrection(
    val correction_id: String,val association_id: String,val reading_id: String,
    val consumer_id: String,val account_number: String,val consumer_name: String,
    val billing_period_id: String,val period_code: String,val requested_by_user_id: String,
    val requested_by_name: String,val old_value: String,val new_value: String,
    val reason: String,val edit_number: Int,val device_captured_at: String,val requested_at: String
)
data class ReviewSupabaseReadingCorrectionRequest(
    val p_correction_id: String,val p_approve: Boolean,val p_review_note: String?
)
interface SupabaseReadingCorrectionApi {
    @GET("rest/v1/association_pending_reading_corrections")
    suspend fun pendingCorrections(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Query("select") select: String = "correction_id,association_id,reading_id,consumer_id,account_number,consumer_name,billing_period_id,period_code,requested_by_user_id,requested_by_name,old_value,new_value,reason,edit_number,device_captured_at,requested_at",
        @Query("association_id") associationFilter: String,@Query("order") order: String = "requested_at.asc"
    ): List<SupabasePendingReadingCorrection>

    @POST("rest/v1/rpc/review_meter_reading_correction")
    suspend fun review(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Body request: ReviewSupabaseReadingCorrectionRequest
    ): Map<String,Any?>
}
