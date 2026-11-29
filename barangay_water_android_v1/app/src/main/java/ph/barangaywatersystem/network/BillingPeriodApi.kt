package ph.barangaywatersystem.network

import retrofit2.http.GET
import retrofit2.http.Header

data class BillingPeriodRecord(
    val id: String,
    val period_code: String,
    val starts_on: String,
    val ends_on: String,
    val status: String
)

data class BillingPeriodListResponse(val items: List<BillingPeriodRecord>)

interface BillingPeriodApi {
    @GET("api/v1/billing-periods")
    suspend fun listBillingPeriods(
        @Header("Authorization") bearer: String
    ): BillingPeriodListResponse
}
