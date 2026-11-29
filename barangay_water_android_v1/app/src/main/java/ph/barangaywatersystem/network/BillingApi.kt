package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Query

data class BillingPenaltySettings(
    val grace_period_days: Int,
    val penalty_type: String,
    val penalty_value: String,
    val updated_at: String? = null
)

data class BillingPenaltySettingsUpdate(
    val grace_period_days: Int,
    val penalty_type: String,
    val penalty_value: String
)

data class ManualBillPenaltyRequest(
    val bill_id: String,
    val amount: String,
    val reason: String
)

data class ManualBillPenaltyResponse(
    val penalty_id: String,
    val bill_id: String,
    val amount: String,
    val penalty_type: String
)

data class BillPenaltyItem(
    val penalty_id: String,
    val amount: String,
    val penalty_type: String,
    val description: String?,
    val days_overdue: Int? = null,
    val created_by_user_id: String? = null,
    val created_at: String? = null
)

data class BillPenaltiesResponse(
    val bill_id: String,
    val base_amount: String,
    val penalty_total: String,
    val paid_amount: String,
    val balance: String,
    val items: List<BillPenaltyItem>
)

interface BillingApi {
    @GET("api/v1/billing/penalty-settings")
    suspend fun getPenaltySettings(
        @Header("Authorization") bearer: String
    ): BillingPenaltySettings

    @PUT("api/v1/billing/penalty-settings")
    suspend fun updatePenaltySettings(
        @Header("Authorization") bearer: String,
        @Body request: BillingPenaltySettingsUpdate
    ): BillingPenaltySettings

    @POST("api/v1/billing/penalties/manual")
    suspend fun addManualPenalty(
        @Header("Authorization") bearer: String,
        @Body request: ManualBillPenaltyRequest
    ): ManualBillPenaltyResponse

    @GET("api/v1/billing/penalties")
    suspend fun listBillPenalties(
        @Header("Authorization") bearer: String,
        @Query("bill_id") billId: String
    ): BillPenaltiesResponse
}
