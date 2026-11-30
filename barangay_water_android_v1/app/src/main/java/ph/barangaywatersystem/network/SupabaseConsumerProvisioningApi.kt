package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

data class ProvisionSupabaseConsumerRequest(
    val association_id: String,
    val consumer_id: String,
    val account_number: String,
    val first_name: String,
    val middle_name: String?,
    val last_name: String,
    val address: String,
    val sitio_purok: String?,
    val contact_number: String?,
    val messenger_account: String? = null,
    val show_meter_photo: Boolean,
    val selfie_storage_path: String
)

data class ProvisionSupabaseConsumerResponse(
    val consumer_id: String,
    val user_id: String,
    val account_number: String,
    val login_email: String,
    val temporary_password: String,
    val must_change_password: Boolean
)

interface SupabaseConsumerProvisioningApi {
    @POST("functions/v1/provision-consumer")
    suspend fun provisionConsumer(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: ProvisionSupabaseConsumerRequest
    ): ProvisionSupabaseConsumerResponse
}
