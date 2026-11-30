package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

data class SupabaseOfficialReceipt(val receipt_number:String,val issued_at:String,val issued_by_user_id:String)

data class SupabaseOutstandingBillRecord(
    val bill_id: String,
    val consumer_id: String,
    val account_number: String,
    val consumer_name: String,
    val billing_period_id: String,
    val total_amount: String,
    val amount_paid: String,
    val balance: String,
    val due_at: String?,
    val status: String
)

data class SupabasePendingPaymentRecord(
    val payment_id: String,
    val consumer_id: String,
    val account_number: String,
    val consumer_name: String,
    val amount: String,
    val method: String,
    val transaction_reference: String?,
    val proof_reference: String?,
    val has_proof_image: Boolean,
    val received_at: String?,
    val recorded_by_user_id: String
)

data class RecordSupabaseCashPaymentRequest(
    val p_association_id: String,
    val p_consumer_id: String,
    val p_bill_id: String?,
    val p_amount: String,
    val p_client_transaction_id: String,
    val p_note: String? = null
)

data class SubmitSupabaseElectronicPaymentRequest(
    val p_association_id: String,
    val p_consumer_id: String,
    val p_bill_id: String?,
    val p_amount: String,
    val p_method: String,
    val p_transaction_reference: String?,
    val p_proof_storage_path: String?,
    val p_client_transaction_id: String
)

data class ReviewSupabaseElectronicPaymentForBillRequest(
    val p_payment_id: String,
    val p_bill_id: String?,
    val p_approve: Boolean,
    val p_note: String?,
    val p_amount_to_apply: String? = null
)

data class ReviewSupabaseElectronicPaymentRequest(
    val p_payment_id: String,
    val p_approve: Boolean,
    val p_note: String?,
    val p_amount_to_apply: String? = null
)

interface SupabasePaymentOperationsApi {
    @GET("rest/v1/payment_receipts")
    suspend fun getOfficialReceipt(
        @Header("apikey") anonKey:String,@Header("Authorization") bearerToken:String,
        @Query("select") select:String = "receipt_number,issued_at,issued_by_user_id",
        @Query("payment_id") paymentFilter:String
    ):List<SupabaseOfficialReceipt>

    @GET("rest/v1/association_outstanding_bills")
    suspend fun outstandingBills(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "bill_id,consumer_id,account_number,consumer_name,billing_period_id,total_amount,amount_paid,balance,due_at,status",
        @Query("association_id") associationFilter: String,
        @Query("order") order: String = "due_at.asc"
    ): List<SupabaseOutstandingBillRecord>

    @GET("rest/v1/association_pending_electronic_payments")
    suspend fun pendingElectronicPayments(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "payment_id,consumer_id,account_number,consumer_name,amount,method,transaction_reference,proof_reference,has_proof_image,received_at,recorded_by_user_id",
        @Query("association_id") associationFilter: String,
        @Query("order") order: String = "received_at.asc"
    ): List<SupabasePendingPaymentRecord>

    @POST("rest/v1/rpc/record_cash_payment")
    suspend fun recordCashPayment(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: RecordSupabaseCashPaymentRequest
    ): Map<String, Any?>

    @POST("rest/v1/rpc/review_electronic_payment")
    suspend fun reviewElectronicPayment(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: ReviewSupabaseElectronicPaymentRequest
    ): Map<String, Any?>

    @POST("rest/v1/rpc/review_electronic_payment_for_bill")
    suspend fun reviewElectronicPaymentForBill(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: ReviewSupabaseElectronicPaymentForBillRequest
    ): Map<String, Any?>

    @POST("rest/v1/rpc/submit_electronic_payment")
    suspend fun submitElectronicPayment(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: SubmitSupabaseElectronicPaymentRequest
    ): Map<String, Any?>
}
