package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

data class AnnouncementDto(
    val id: String,
    val association_id: String,
    val title: String,
    val body: String,
    val created_at: String,
    val published_at: String?,
    val expires_at: String?,
    val status: String
)

data class AnnouncementCommentDto(
    val id: String,
    val association_id: String,
    val announcement_id: String,
    val consumer_id: String,
    val comment_text: String,
    val created_at: String,
    val status: String,
    val first_viewed_at: String?,
    val first_replied_at: String?
)

data class AnnouncementReplyDto(
    val id: String,
    val comment_id: String,
    val replied_by_user_id: String,
    val reply_text: String,
    val created_at: String
)

data class CommentDeletionRequestDto(
    val request_id:String,val association_id:String,val comment_id:String,val comment_text:String,
    val requested_by_user_id:String,val reason:String,val requested_at:String,val requested_by_name:String
)

data class UserNotificationDto(
    val id: String,
    val association_id: String?,
    val title: String,
    val body: String,
    val notification_type: String,
    val related_entity_type: String?,
    val related_entity_id: String?,
    val created_at: String,
    val read_at: String?
)

data class PublishAnnouncementRequest(
    val p_association_id: String,
    val p_title: String,
    val p_body: String,
    val p_expires_at: String? = null
)
data class AnnouncementRecipientDto(val user_id: String, val account_number: String, val full_name: String, val sitio_purok: String?)
data class AnnouncementRecipientListRequest(val p_association_id: String)
data class AnnouncementAcknowledgementDto(val recipient_user_id: String, val account_number: String, val consumer_name: String, val acknowledged_at: String?)
data class AnnouncementAcknowledgementRequest(val p_announcement_id: String)
data class ConsumerAnnouncementStatusDto(val announcement_id: String, val acknowledged_at: String?, val reminder_count: Int)
data class PublishTargetedAnnouncementRequest(
    val p_association_id: String, val p_title: String, val p_body: String,
    val p_recipient_user_ids: List<String>, val p_expires_at: String? = null
)
data class PostAnnouncementCommentRequest(val p_announcement_id: String, val p_comment: String)
data class ReplyAnnouncementCommentRequest(val p_comment_id: String, val p_reply: String)
data class MarkNotificationReadRequest(val p_notification_id: String)
data class AcknowledgeAnnouncementRequest(val p_announcement_id: String)
data class RecordCommentViewRequest(val p_comment_id: String)
data class RequestCommentDeletionRequest(val p_comment_id: String, val p_reason: String)
data class ReviewCommentDeletionRequest(val p_request_id: String, val p_approve: Boolean, val p_note: String? = null)

/** Uses the caller JWT; RLS and database RPC permissions enforce association scope. */
interface SupabaseCommunityApi {
    @GET("rest/v1/announcement_recipient_status")
    suspend fun getMyAnnouncementStatuses(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "announcement_id,acknowledged_at,reminder_count",
        @Query("acknowledged_at") acknowledgedFilter: String = "not.is.null",
        @Query("limit") limit: Int = 500
    ): List<ConsumerAnnouncementStatusDto>

    @GET("rest/v1/association_comment_deletion_queue")
    suspend fun getPendingCommentDeletions(
        @Header("apikey") anonKey:String,@Header("Authorization") bearerToken:String,
        @Query("select") select:String = "request_id,association_id,comment_id,comment_text,requested_by_user_id,reason,requested_at,requested_by_name",
        @Query("association_id") associationFilter:String,@Query("order") order:String = "requested_at.asc"
    ):List<CommentDeletionRequestDto>

    @GET("rest/v1/announcements")
    suspend fun getAnnouncements(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,association_id,title,body,created_at,published_at,expires_at,status",
        @Query("association_id") associationFilter: String,
        @Query("status") statusFilter: String = "eq.published",
        @Query("order") order: String = "published_at.desc"
    ): List<AnnouncementDto>

    @GET("rest/v1/announcement_comments")
    suspend fun getAnnouncementComments(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,association_id,announcement_id,consumer_id,comment_text,created_at,status,first_viewed_at,first_replied_at",
        @Query("association_id") associationFilter: String,
        @Query("status") statusFilter: String = "eq.visible",
        @Query("order") order: String = "created_at.asc"
    ): List<AnnouncementCommentDto>

    @GET("rest/v1/announcement_comment_replies")
    suspend fun getCommentReplies(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,comment_id,replied_by_user_id,reply_text,created_at",
        @Query("comment_id") commentFilter: String
    ): List<AnnouncementReplyDto>

    @GET("rest/v1/user_notifications")
    suspend fun getNotifications(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,association_id,title,body,notification_type,related_entity_type,related_entity_id,created_at,read_at",
        @Query("order") order: String = "created_at.desc",
        @Query("limit") limit: Int = 100
    ): List<UserNotificationDto>

    @POST("rest/v1/rpc/publish_association_announcement")
    suspend fun publishAnnouncement(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: PublishAnnouncementRequest
    ): String

    @POST("rest/v1/rpc/list_announcement_acknowledgements")
    suspend fun getAnnouncementAcknowledgements(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: AnnouncementAcknowledgementRequest
    ): List<AnnouncementAcknowledgementDto>

    @POST("rest/v1/rpc/list_announcement_recipients")
    suspend fun getAnnouncementRecipients(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: AnnouncementRecipientListRequest
    ): List<AnnouncementRecipientDto>

    @POST("rest/v1/rpc/publish_targeted_association_announcement")
    suspend fun publishTargetedAnnouncement(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: PublishTargetedAnnouncementRequest
    ): String

    @POST("rest/v1/rpc/post_announcement_comment")
    suspend fun postComment(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: PostAnnouncementCommentRequest
    ): String

    @POST("rest/v1/rpc/reply_to_announcement_comment")
    suspend fun replyToComment(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: ReplyAnnouncementCommentRequest
    ): String

    @POST("rest/v1/rpc/record_announcement_comment_view")
    suspend fun recordCommentView(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: RecordCommentViewRequest
    )

    @POST("rest/v1/rpc/request_announcement_comment_deletion")
    suspend fun requestCommentDeletion(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: RequestCommentDeletionRequest
    ): String

    @POST("rest/v1/rpc/review_announcement_comment_deletion")
    suspend fun reviewCommentDeletion(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: ReviewCommentDeletionRequest
    ): Map<String, Any?>

    @POST("rest/v1/rpc/acknowledge_association_announcement")
    suspend fun acknowledgeAnnouncement(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: AcknowledgeAnnouncementRequest
    ): String

    @POST("rest/v1/rpc/mark_notification_read")
    suspend fun markNotificationRead(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: MarkNotificationReadRequest
    )
}
