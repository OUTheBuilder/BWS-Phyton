package ph.barangaywatersystem.network

import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query

interface SupabaseReadingQueryApi {
    @GET("rest/v1/billing_periods")
    suspend fun listBillingPeriods(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,period_code,starts_on,ends_on,status",
        @Query("association_id") associationFilter: String,
        @Query("order") order: String = "starts_on.desc"
    ): List<BillingPeriodRecord>

    @GET("rest/v1/association_outstanding_readings")
    suspend fun listOutstanding(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "consumer_id,account_number,first_name,last_name,address,sitio_purok,route_order",
        @Query("association_id") associationFilter: String,
        @Query("billing_period_id") periodFilter: String,
        @Query("order") order: String = "route_order.asc.nullslast,account_number.asc"
    ): List<OutstandingReadingConsumer>
}
