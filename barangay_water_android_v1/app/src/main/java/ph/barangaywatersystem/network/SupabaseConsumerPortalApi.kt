package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

data class SupabaseConsumerPaymentAccounts(val gcash_number: String?, val maya_number: String?)
data class SupabaseConsumerOnlinePaymentRequest(
    val p_association_id: String,
    val p_consumer_id: String,
    val p_bill_id: String?,
    val p_amount: String,
    val p_method: String,
    val p_transaction_reference: String?,
    val p_proof_storage_path: String?,
    val p_client_transaction_id: String
)

interface SupabaseConsumerPortalApi {
    @GET("rest/v1/consumers")
    suspend fun getConsumerProfile(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,association_id,account_number,first_name,middle_name,last_name,address,sitio_purok,contact_number,status,show_meter_photo",
        @Query("id") consumerFilter: String
    ): List<ConsumerPortalProfile>

    @GET("rest/v1/consumer_bill_portal")
    suspend fun getBills(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "bill_id,period_code,total_amount,base_amount,penalty_amount,amount_paid,balance,due_at,status"
    ): List<ConsumerBillRecord>

    @GET("rest/v1/consumer_meter_reading_portal")
    suspend fun getReadings(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "reading_id,period_code,previous_reading,current_reading,consumption,captured_at,photo_reference,comment,meter_photo_visible"
    ): List<ConsumerReadingRecord>

    @GET("rest/v1/consumer_payment_accounts")
    suspend fun getPaymentAccounts(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "gcash_number,maya_number"
    ): List<SupabaseConsumerPaymentAccounts>

    @GET("rest/v1/consumer_payment_portal")
    suspend fun getPaymentHistory(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "payment_id,amount,method,status,transaction_reference,received_at,verified_at,verification_note,has_proof_image",
        @Query("order") order: String = "received_at.desc"
    ): List<ConsumerPaymentHistoryRecord>

    @POST("rest/v1/rpc/submit_electronic_payment")
    suspend fun submitElectronicPayment(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: SupabaseConsumerOnlinePaymentRequest
    ): Map<String, Any?>
}
