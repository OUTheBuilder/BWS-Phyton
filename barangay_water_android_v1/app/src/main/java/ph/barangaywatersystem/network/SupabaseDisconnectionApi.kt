package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

data class SupabaseDisconnectionRequest(
    val id: String,val association_id: String,val consumer_id: String,val account_number: String,
    val consumer_name: String,val bill_id: String?,val requested_by_user_id: String,
    val requested_at: String,val reason: String,val status: String,
    val reviewed_by_user_id: String?,val reviewed_at: String?,val review_note: String?,
    val executed_by_user_id: String?,val executed_at: String?,val execution_result: String?,val execution_note: String?
)
data class ReviewSupabaseDisconnectionRequest(val p_request_id: String,val p_approve: Boolean,val p_note: String?)
data class ExecuteSupabaseDisconnectionRequest(val p_request_id: String,val p_result: String,val p_note: String?)

interface SupabaseDisconnectionApi {
    @GET("rest/v1/association_disconnection_queue")
    suspend fun listQueue(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,association_id,consumer_id,account_number,consumer_name,bill_id,requested_by_user_id,requested_at,reason,status,reviewed_by_user_id,reviewed_at,review_note,executed_by_user_id,executed_at,execution_result,execution_note",
        @Query("association_id") associationFilter: String,@Query("order") order: String = "requested_at.desc"
    ): List<SupabaseDisconnectionRequest>

    @POST("rest/v1/rpc/review_disconnection_request")
    suspend fun review(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Body request: ReviewSupabaseDisconnectionRequest
    ): Map<String,Any?>

    @POST("rest/v1/rpc/record_disconnection_execution")
    suspend fun recordExecution(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Body request: ExecuteSupabaseDisconnectionRequest
    ): Map<String,Any?>
}
