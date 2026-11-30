package ph.barangaywatersystem.network

import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Body
import retrofit2.http.Query

data class SupabasePaymentSettingsRecord(
    val gcash_number: String?,
    val maya_number: String?
)
data class SaveSupabasePaymentSettingsRequest(
    val p_association_id: String,
    val p_gcash_number: String?,
    val p_maya_number: String?
)

interface SupabasePaymentSettingsApi {
    @GET("rest/v1/association_payment_settings")
    suspend fun getSettings(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "gcash_number,maya_number",
        @Query("association_id") associationFilter: String,
        @Query("limit") limit: Int = 1
    ): List<SupabasePaymentSettingsRecord>

    @POST("rest/v1/rpc/save_association_payment_settings")
    suspend fun saveSettings(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: SaveSupabasePaymentSettingsRequest
    ): Map<String, Any?>
}
