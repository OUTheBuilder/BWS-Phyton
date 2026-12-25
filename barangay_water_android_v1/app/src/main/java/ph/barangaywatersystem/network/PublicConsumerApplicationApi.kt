package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST

data class PublicAssociationChoice(
    val id: String,
    val name: String,
    val barangay_name: String
) {
    val displayName: String get() = "$name · $barangay_name"
}

data class PublicAssociationDirectoryResponse(val items: List<PublicAssociationChoice>)

data class SubmitConsumerApplicationRequest(
    val association_id: String,
    val first_name: String,
    val middle_name: String?,
    val last_name: String,
    val address: String,
    val sitio_purok: String?,
    val contact_number: String?,
    val messenger_account: String?,
    val selfie_mime_type: String,
    val selfie_base64: String
)

data class SubmitConsumerApplicationResponse(
    val application_id: String,
    val status: String,
    val message: String
)

interface PublicConsumerApplicationApi {
    @GET("functions/v1/public-associations")
    suspend fun associations(
        @Header("apikey") anonKey: String
    ): PublicAssociationDirectoryResponse

    @POST("functions/v1/create-consumer-application")
    suspend fun submit(
        @Header("apikey") anonKey: String,
        @Body request: SubmitConsumerApplicationRequest
    ): SubmitConsumerApplicationResponse
}
