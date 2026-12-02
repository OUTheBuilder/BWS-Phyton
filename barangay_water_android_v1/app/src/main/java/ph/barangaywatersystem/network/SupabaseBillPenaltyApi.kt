package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

data class SupabaseManualBillPenaltyRequest(
    val p_bill_id: String,
    val p_amount: String,
    val p_description: String
)

data class SupabaseBillPenaltyRecord(
    val id: String,
    val amount: String,
    val penalty_type: String,
    val description: String?,
    val days_overdue: Int?,
    val created_by_user_id: String?,
    val created_at: String?
)

interface SupabaseBillPenaltyApi {
    @POST("rest/v1/rpc/add_manual_bill_penalty")
    suspend fun addManualPenalty(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: SupabaseManualBillPenaltyRequest
    ): String

    @GET("rest/v1/bill_penalties")
    suspend fun listBillPenalties(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,amount,penalty_type,description,days_overdue,created_by_user_id,created_at",
        @Query("association_id") associationFilter: String,
        @Query("bill_id") billFilter: String,
        @Query("order") order: String = "created_at.asc"
    ): List<SupabaseBillPenaltyRecord>
}
