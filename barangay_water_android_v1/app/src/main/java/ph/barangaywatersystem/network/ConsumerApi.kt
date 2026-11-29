package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.POST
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
    val status: String,
    val has_selfie: Boolean = false
)

data class ConsumerCreateRequest(
    val account_number: String,
    val first_name: String,
    val middle_name: String? = null,
    val last_name: String,
    val address: String,
    val sitio_purok: String? = null,
    val contact_number: String? = null,
    val show_meter_photo: Boolean = false,
    val selfie_image_base64: String? = null,
    val selfie_content_type: String? = null
)

data class ConsumerAccountCreateRequest(val username: String? = null)

data class ConsumerAccountCreatedRecord(
    val user_id: String,
    val consumer_id: String,
    val account_number: String,
    val username: String,
    val temporary_password: String,
    val must_change_password: Boolean,
    val message: String
)

data class ConsumerListResponse(
    val items: List<ConsumerRecord>,
    val limit: Int,
    val offset: Int
)

interface ConsumerApi {
    @POST("api/v1/consumers/{consumerId}/account")
    suspend fun createConsumerAccount(
        @Header("Authorization") bearer: String,
        @retrofit2.http.Path("consumerId") consumerId: String,
        @Body request: ConsumerAccountCreateRequest
    ): ConsumerAccountCreatedRecord

    @POST("api/v1/consumers")
    suspend fun createConsumer(
        @Header("Authorization") bearer: String,
        @Body request: ConsumerCreateRequest
    ): ConsumerRecord

    @GET("api/v1/consumers")
    suspend fun listConsumers(
        @Header("Authorization") bearer: String,
        @Query("search") search: String? = null,
        @Query("limit") limit: Int = 100,
        @Query("offset") offset: Int = 0
    ): ConsumerListResponse
}
