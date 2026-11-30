package ph.barangaywatersystem.network

import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query

data class OutstandingReadingConsumer(
    val consumer_id: String,
    val account_number: String,
    val first_name: String,
    val last_name: String,
    val address: String,
    val sitio_purok: String? = null,
    val route_order: Int? = null
)

interface OutstandingReadingsApi {
    @GET("api/v1/meter-readings/outstanding")
    suspend fun listOutstanding(
        @Header("Authorization") bearer: String,
        @Query("billing_period_id") billingPeriodId: String,
        @Query("search") search: String? = null
    ): List<OutstandingReadingConsumer>
}
