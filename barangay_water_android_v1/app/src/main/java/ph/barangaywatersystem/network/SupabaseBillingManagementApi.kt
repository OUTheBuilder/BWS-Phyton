package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

data class SupabaseRatePlan(
    val id: String,val name: String,val version: Int,val rate_per_cubic_meter: String,
    val minimum_charge: String,val maintenance_fee: String,val is_active: Boolean
)
data class SupabaseBillingSettings(
    val grace_period_days: Int,val penalty_type: String,val penalty_value: String,
    val bill_due_days_after_issue: Int = 14
)
data class SupabaseOverdueBill(
    val bill_id: String,val account_number: String,val consumer_name: String,
    val total_amount: String,val due_at: String,val calendar_days_overdue: Int,
    val grace_period_days: Int,val penalty_total: String
)
data class SaveRatePlanRequest(
    val p_association_id: String,val p_name: String,val p_rate_per_cubic_meter: String,
    val p_minimum_charge: String,val p_maintenance_fee: String
)
data class SaveBillingSettingsRequest(
    val p_association_id: String,val p_grace_period_days: Int,
    val p_penalty_type: String,val p_penalty_value: String
)
data class SaveBillDueDaysRequest(val p_association_id: String,val p_due_days: Int)
data class GenerateBillsRequest(
    val p_association_id: String,val p_billing_period_id: String,val p_due_at: String
)

data class BulkStatementConsumer(
    val account_number: String,
    val first_name: String,
    val middle_name: String?,
    val last_name: String,
    val address: String,
    val sitio_purok: String?
)
data class BulkStatementAmount(val amount: String)
data class BulkStatementAllocation(val amount_applied: String)
data class BulkStatementBill(
    val id: String,
    val total_amount: String,
    val due_at: String?,
    val status: String,
    val consumer: BulkStatementConsumer,
    val items: List<BulkStatementAmount> = emptyList(),
    val allocations: List<BulkStatementAllocation> = emptyList(),
    val penalties: List<BulkStatementAmount> = emptyList()
)

interface SupabaseBillingManagementApi {
    @GET("rest/v1/bills")
    suspend fun listBulkStatementBills(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,total_amount,due_at,status,consumer:consumers!bills_association_id_consumer_id_fkey(account_number,first_name,middle_name,last_name,address,sitio_purok),items:bill_items(amount),allocations:payment_allocations(amount_applied),penalties:bill_penalties(amount)",
        @Query("association_id") associationFilter: String,
        @Query("billing_period_id") periodFilter: String,
        @Query("order") order: String = "consumer.account_number.asc"
    ): List<BulkStatementBill>

    @GET("rest/v1/rate_plans")
    suspend fun listRatePlans(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,name,version,rate_per_cubic_meter,minimum_charge,maintenance_fee,is_active",
        @Query("association_id") associationFilter: String,@Query("order") order: String = "version.desc"
    ): List<SupabaseRatePlan>

    @GET("rest/v1/association_billing_settings")
    suspend fun getBillingSettings(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Query("select") select: String = "grace_period_days,penalty_type,penalty_value,bill_due_days_after_issue",
        @Query("association_id") associationFilter: String
    ): List<SupabaseBillingSettings>

    @GET("rest/v1/association_overdue_bills")
    suspend fun overdueBills(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Query("select") select: String = "bill_id,account_number,consumer_name,total_amount,due_at,calendar_days_overdue,grace_period_days,penalty_total",
        @Query("association_id") associationFilter: String,@Query("order") order: String = "due_at.asc"
    ): List<SupabaseOverdueBill>

    @POST("rest/v1/rpc/save_association_rate_plan")
    suspend fun saveRatePlan(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Body request: SaveRatePlanRequest
    ): String

    @POST("rest/v1/rpc/save_association_billing_settings")
    suspend fun saveBillingSettings(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Body request: SaveBillingSettingsRequest
    ): Map<String, Any?>

    @POST("rest/v1/rpc/save_bill_due_days_after_issue")
    suspend fun saveBillDueDays(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Body request: SaveBillDueDaysRequest
    ): Map<String, Any?>

    @POST("rest/v1/rpc/generate_bills_for_period")
    suspend fun generateBills(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Body request: GenerateBillsRequest
    ): Map<String, Any?>
}
