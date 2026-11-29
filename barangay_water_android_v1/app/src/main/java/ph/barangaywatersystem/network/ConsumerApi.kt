package ph.barangaywatersystem.network

import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query

data class ConsumerRecord(
    val id: String,
    val association_id: String,
    val account_number: String,
    val first_name: String,
    val middle_name: String? = null,
    val last_name: String,
    val address: String,
    val sitio_purok: String? = null,
    val contact_number: String? = null,
    val status: String
)

data class ConsumerListResponse(
    val items: List<ConsumerRecord>,
    val limit: Int,
    val offset: Int
)

interface ConsumerApi {
    @GET("api/v1/consumers")
    suspend fun listConsumers(
        @Header("Authorization") bearer: String,
        @Query("search") search: String? = null,
        @Query("limit") limit: Int = 100,
        @Query("offset") offset: Int = 0
    ): ConsumerListResponse
}
