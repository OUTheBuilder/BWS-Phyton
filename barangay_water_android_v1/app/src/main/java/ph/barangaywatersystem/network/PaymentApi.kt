package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import okhttp3.ResponseBody

data class OutstandingBillRecord(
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

data class OutstandingBillListResponse(val items: List<OutstandingBillRecord>)

data class CashPaymentRequest(
    val consumer_id: String,
    val bill_id: String,
    val amount: String
)

data class OnlinePaymentEntryRequest(
    val consumer_id: String,
    val amount: String,
    val method: String,
    val transaction_reference: String,
    val proof_reference: String? = null
)

data class PendingOnlinePaymentRecord(
    val payment_id: String,
    val consumer_id: String,
    val account_number: String,
    val consumer_name: String,
    val amount: String,
    val method: String,
    val transaction_reference: String?,
    val proof_reference: String?,
    val has_proof_image: Boolean = false,
    val received_at: String?,
    val recorded_by_user_id: String
)

data class PendingOnlinePaymentListResponse(val items: List<PendingOnlinePaymentRecord>)

data class PaymentVerificationRequest(
    val approved: Boolean,
    val bill_id: String? = null,
    val note: String? = null
)

data class PaymentActionResponse(
    val payment_id: String,
    val status: String
)

data class PaymentReceiptAllocation(
    val period_code: String,
    val amount_applied: String
)

data class PaymentReceiptRecord(
    val receipt_number: String,
    val association_name: String,
    val consumer_name: String,
    val account_number: String,
    val amount: String,
    val method: String,
    val status: String,
    val transaction_reference: String?,
    val received_at: String?,
    val recorded_by: String,
    val verified_by: String?,
    val verified_at: String?,
    val allocations: List<PaymentReceiptAllocation>,
    val note: String?
)

interface PaymentApi {
    @GET("api/v1/payments/{paymentId}/proof")
    suspend fun getPaymentProof(
        @Header("Authorization") bearer: String,
        @Path("paymentId") paymentId: String
    ): ResponseBody

    @GET("api/v1/payments/{paymentId}/receipt")
    suspend fun getReceipt(
        @Header("Authorization") bearer: String,
        @Path("paymentId") paymentId: String
    ): PaymentReceiptRecord

    @GET("api/v1/payments/outstanding-bills")
    suspend fun outstandingBills(
        @Header("Authorization") bearer: String
    ): OutstandingBillListResponse

    @POST("api/v1/payments/cash")
    suspend fun recordCashPayment(
        @Header("Authorization") bearer: String,
        @Body request: CashPaymentRequest
    ): PaymentActionResponse

    @POST("api/v1/payments/online-submissions")
    suspend fun addOnlinePaymentForVerification(
        @Header("Authorization") bearer: String,
        @Body request: OnlinePaymentEntryRequest
    ): PaymentActionResponse

    @GET("api/v1/payments/pending-online")
    suspend fun pendingOnlinePayments(
        @Header("Authorization") bearer: String
    ): List<PendingOnlinePaymentRecord>

    @POST("api/v1/payments/{paymentId}/verify")
    suspend fun verifyOnlinePayment(
        @Header("Authorization") bearer: String,
        @Path("paymentId") paymentId: String,
        @Body request: PaymentVerificationRequest
    ): PaymentActionResponse
}
