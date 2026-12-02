package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PATCH
import retrofit2.http.Query

data class SupabasePasswordGrantRequest(val email: String, val password: String)
data class SupabaseRefreshGrantRequest(val refresh_token: String)
data class SupabasePasswordUpdateRequest(val password: String)
data class SupabaseAuthUser(val id: String, val email: String?)
data class SupabaseAuthSession(
    val access_token: String,
    val refresh_token: String,
    val token_type: String,
    val expires_in: Long,
    val user: SupabaseAuthUser
)
data class SupabaseProfileRecord(
    val id: String,
    val username: String?,
    val first_name: String,
    val middle_name: String?,
    val last_name: String,
    val account_type: String,
    val consumer_id: String?,
    val is_active: Boolean,
    val must_change_password: Boolean
)
data class SupabaseMembershipRecord(val association_id: String)
data class SupabaseAssociationChoice(val id: String,val name: String)
data class SupabaseEffectivePermissionRow(val permission_code: String)
data class SupabaseEffectivePermissionsRequest(val p_association_id: String)

data class SupabaseDeviceEnrollmentRequest(
    val p_association_id: String,
    val p_device_key: String,
    val p_device_name: String
)

/** Supabase Auth and PostgREST endpoints. The public anon key is not a secret. */
interface SupabaseAuthApi {
    @POST("auth/v1/token?grant_type=password")
    suspend fun signIn(
        @Header("apikey") anonKey: String,
        @Body request: SupabasePasswordGrantRequest
    ): SupabaseAuthSession

    @POST("auth/v1/token?grant_type=refresh_token")
    suspend fun refresh(
        @Header("apikey") anonKey: String,
        @Body request: SupabaseRefreshGrantRequest
    ): SupabaseAuthSession

    @PATCH("auth/v1/user")
    suspend fun updatePassword(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: SupabasePasswordUpdateRequest
    ): SupabaseAuthUser

    @POST("rest/v1/rpc/mark_initial_password_changed")
    suspend fun markInitialPasswordChanged(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String
    )

    @GET("auth/v1/user")
    suspend fun currentUser(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String
    ): SupabaseAuthUser

    @GET("rest/v1/user_profiles")
    suspend fun getProfile(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,username,first_name,middle_name,last_name,account_type,consumer_id,is_active,must_change_password",
        @Query("id") userIdFilter: String
    ): List<SupabaseProfileRecord>

    @GET("rest/v1/association_memberships")
    suspend fun getActiveMemberships(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "association_id",
        @Query("user_id") userIdFilter: String,
        @Query("is_active") activeFilter: String = "eq.true",
        @Query("limit") limit: Int = 20
    ): List<SupabaseMembershipRecord>

    @GET("rest/v1/associations")
    suspend fun getAssociationChoices(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,name",
        @Query("id") idFilter: String
    ): List<SupabaseAssociationChoice>

    @POST("rest/v1/rpc/get_my_effective_permissions")
    suspend fun myEffectivePermissions(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: SupabaseEffectivePermissionsRequest
    ): List<SupabaseEffectivePermissionRow>

    @POST("rest/v1/rpc/request_reading_device_enrollment")
    suspend fun requestDeviceEnrollment(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: SupabaseDeviceEnrollmentRequest
    ): String
}
