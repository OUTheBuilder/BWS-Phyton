package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import okhttp3.ResponseBody

data class ConsumerPortalProfile(
    val consumer_id: String,
    val association_id: String,
    val account_number: String,
    val first_name: String,
    val middle_name: String?,
    val last_name: String,
    val address: String,
    val sitio_purok: String?,
    val contact_number: String?,
    val status: String,
    val show_meter_photo: Boolean
)

data class ConsumerBillRecord(
    val bill_id: String,
    val period_code: String,
    val total_amount: String,
    val base_amount: String = total_amount,
    val penalty_amount: String = "0.00",
    val amount_paid: String,
    val balance: String,
    val due_at: String?,
    val status: String
)

data class ConsumerBillListResponse(val items: List<ConsumerBillRecord>)

data class ConsumerReadingRecord(
    val reading_id: String,
    val period_code: String,
    val previous_reading: String,
    val current_reading: String,
    val consumption: String,
    val captured_at: String?,
    val photo_reference: String?,
    val comment: String?
)

data class ConsumerReadingListResponse(
    val items: List<ConsumerReadingRecord>,
    val meter_photo_visible: Boolean
)

data class ConsumerPaymentAccounts(
    val gcash_number: String?,
    val maya_number: String?
)

data class ConsumerOnlinePaymentRequest(
    val bill_id: String,
    val amount: String,
    val method: String,
    val transaction_reference: String,
    val proof_reference: String? = null,
    val proof_image_base64: String? = null,
    val proof_content_type: String? = null
)

data class ConsumerPaymentSubmissionResponse(
    val payment_id: String,
    val status: String,
    val amount: String,
    val method: String,
    val transaction_reference: String?,
    val message: String
)

data class ConsumerPaymentHistoryRecord(
    val payment_id: String,
    val amount: String,
    val method: String,
    val status: String,
    val transaction_reference: String?,
    val received_at: String?,
    val verified_at: String?,
    val verification_note: String?,
    val has_proof_image: Boolean = false
)

data class ConsumerPaymentHistoryResponse(val items: List<ConsumerPaymentHistoryRecord>)

interface ConsumerPortalApi {
    @GET("api/v1/consumer-portal/profile")
    suspend fun profile(@Header("Authorization") bearer: String): ConsumerPortalProfile

    @GET("api/v1/consumer-portal/bills")
    suspend fun bills(@Header("Authorization") bearer: String): ConsumerBillListResponse

    @GET("api/v1/consumer-portal/readings")
    suspend fun readings(@Header("Authorization") bearer: String): ConsumerReadingListResponse

    @GET("api/v1/consumer-portal/readings/{reading_id}/photo")
    suspend fun meterPhoto(
        @Header("Authorization") bearer: String,
        @Path("reading_id") readingId: String
    ): ResponseBody

    @GET("api/v1/consumer-portal/payment-accounts")
    suspend fun paymentAccounts(@Header("Authorization") bearer: String): ConsumerPaymentAccounts

    @POST("api/v1/consumer-portal/payments")
    suspend fun submitOnlinePayment(
        @Header("Authorization") bearer: String,
        @Body request: ConsumerOnlinePaymentRequest
    ): ConsumerPaymentSubmissionResponse

    @GET("api/v1/consumer-portal/payments")
    suspend fun paymentHistory(@Header("Authorization") bearer: String): ConsumerPaymentHistoryResponse
}
