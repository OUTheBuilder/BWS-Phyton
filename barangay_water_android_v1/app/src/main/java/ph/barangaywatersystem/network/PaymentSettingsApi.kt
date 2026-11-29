package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PUT

data class PaymentAccountSettings(
    val association_id: String,
    val association_name: String,
    val gcash_number: String?,
    val maya_number: String?,
    val updated_at: String?
)

data class PaymentAccountSettingsUpdate(
    val gcash_number: String?,
    val maya_number: String?
)

interface PaymentSettingsApi {
    @GET("api/v1/payments/account-settings")
    suspend fun getAccountSettings(
        @Header("Authorization") bearer: String
    ): PaymentAccountSettings

    @PUT("api/v1/payments/account-settings")
    suspend fun updateAccountSettings(
        @Header("Authorization") bearer: String,
        @Body request: PaymentAccountSettingsUpdate
    ): PaymentAccountSettings
}
