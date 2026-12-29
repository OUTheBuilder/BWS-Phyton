package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

data class ProvisionApprovedConsumerRequest(
    val association_id: String,
    val application_id: String
)

data class ProvisionApprovedConsumerResponse(
    val consumer_id: String,
    val user_id: String,
    val account_number: String,
    val login_email: String,
    val temporary_password: String,
    val must_change_password: Boolean
)

/** Creates credentials only for a previously approved application in the caller's association. */
interface SupabaseApprovedConsumerProvisioningApi {
    @POST("functions/v1/provision-approved-consumer")
    suspend fun provisionApprovedConsumer(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: ProvisionApprovedConsumerRequest
    ): ProvisionApprovedConsumerResponse
}
