package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

data class AssociationRoleRecord(
    val id: String,
    val name: String
)

data class StaffCreateRequest(
    val username: String,
    val temporary_password: String,
    val first_name: String,
    val middle_name: String? = null,
    val last_name: String,
    val role_id: String
)

data class StaffCreatedRecord(
    val id: String,
    val username: String,
    val role: String,
    val must_change_password: Boolean
)

data class AssociationStaffRecord(
    val id: String,
    val username: String,
    val first_name: String,
    val middle_name: String? = null,
    val last_name: String,
    val role: String,
    val is_active: Boolean,
    val must_change_password: Boolean
)

interface StaffApi {
    @GET("api/v1/organizations/associations/{associationId}/roles")
    suspend fun listRoles(
        @Header("Authorization") bearer: String,
        @Path("associationId") associationId: String
    ): List<AssociationRoleRecord>

    @GET("api/v1/staff")
    suspend fun listStaff(
        @Header("Authorization") bearer: String
    ): List<AssociationStaffRecord>

    @POST("api/v1/staff")
    suspend fun createStaff(
        @Header("Authorization") bearer: String,
        @Body request: StaffCreateRequest
    ): StaffCreatedRecord
}
