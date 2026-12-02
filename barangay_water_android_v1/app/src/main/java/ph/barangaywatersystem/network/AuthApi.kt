package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST

/**
 * API contracts matching backend v0.6.
 *
 * Keep credentials out of logs and never persist the user's password.
 * The returned access token must be stored only in a private, protected session store.
 */
data class LoginResponse(
    val access_token: String,
    val token_type: String,
    val must_change_password: Boolean
)

data class StaffProfile(
    val id: String,
    val username: String,
    val first_name: String,
    val middle_name: String?,
    val last_name: String,
    val account_type: String,
    val association_id: String?,
    val consumer_id: String? = null,
    val must_change_password: Boolean
)

data class EffectivePermissionsResponse(val permissions: List<String> = emptyList())

data class PasswordChangeRequest(
    val current_password: String,
    val new_password: String
)

data class DeviceEnrollRequest(
    val device_key: String,
    val device_name: String
)

data class DeviceEnrollResponse(
    val device_id: String,
    val status: String,
    val message: String
)

interface AuthApi {
    @POST("api/v1/staff/change-password")
    suspend fun changePassword(
        @Header("Authorization") bearer: String,
        @Body request: PasswordChangeRequest
    )

    @FormUrlEncoded
    @POST("api/v1/auth/login")
    suspend fun login(
        @Field("username") username: String,
        @Field("password") password: String
    ): LoginResponse

    @GET("api/v1/auth/me")
    suspend fun me(@Header("Authorization") bearer: String): StaffProfile

    @GET("api/v1/auth/me/permissions")
    suspend fun myPermissions(@Header("Authorization") bearer: String): EffectivePermissionsResponse

    @POST("api/v1/reading-devices/enroll")
    suspend fun enrollDevice(
        @Header("Authorization") bearer: String,
        @Body request: DeviceEnrollRequest
    ): DeviceEnrollResponse
}
