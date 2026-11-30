package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

data class PublishAnnouncementRequest(
    val p_association_id: String,
    val p_title: String,
    val p_body: String,
    val p_expires_at: String? = null
)

data class PostAnnouncementCommentRequest(
    val p_announcement_id: String,
    val p_comment: String
)

data class ReplyAnnouncementCommentRequest(
    val p_comment_id: String,
    val p_reply: String
)

data class MarkNotificationReadRequest(val p_notification_id: String)

/**
 * Authenticated RPC contract for association announcements and consumer comments.
 * Uses the caller's Supabase JWT; authorization is enforced in PostgreSQL RPCs.
 */
interface SupabaseCommunityApi {
    @POST("rest/v1/rpc/publish_association_announcement")
    suspend fun publishAnnouncement(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: PublishAnnouncementRequest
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

    @POST("rest/v1/rpc/mark_notification_read")
    suspend fun markNotificationRead(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: MarkNotificationReadRequest
    )
}
