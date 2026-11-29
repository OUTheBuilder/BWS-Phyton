package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.PATCH

data class AssociationRoleRecord(
    val id: String,
    val name: String
)

data class AssociationRoleCreateRequest(val name: String)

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


data class PermissionCatalogItem(
    val code: String,
    val description: String
)

data class RolePermissionUpdateRequest(
    val permission_codes: List<String>
)

data class RolePermissionUpdateResponse(
    val role_id: String,
    val permission_codes: List<String>
)

interface StaffApi {
    @POST("api/v1/organizations/associations/{associationId}/roles")
    suspend fun createRole(
        @Header("Authorization") bearer: String,
        @Path("associationId") associationId: String,
        @Body request: AssociationRoleCreateRequest
    ): AssociationRoleRecord

    @GET("api/v1/organizations/associations/{associationId}/roles")
    suspend fun listRoles(
        @Header("Authorization") bearer: String,
        @Path("associationId") associationId: String
    ): List<AssociationRoleRecord>

    @GET("api/v1/organizations/permissions/catalog")
    suspend fun permissionCatalog(
        @Header("Authorization") bearer: String
    ): List<PermissionCatalogItem>

    @GET("api/v1/organizations/roles/{roleId}/permissions")
    suspend fun getRolePermissions(
        @Header("Authorization") bearer: String,
        @Path("roleId") roleId: String
    ): RolePermissionUpdateResponse

    @PUT("api/v1/organizations/roles/{roleId}/permissions")
    suspend fun replaceRolePermissions(
        @Header("Authorization") bearer: String,
        @Path("roleId") roleId: String,
        @Body request: RolePermissionUpdateRequest
    ): RolePermissionUpdateResponse

    @GET("api/v1/staff")
    suspend fun listStaff(
        @Header("Authorization") bearer: String
    ): List<AssociationStaffRecord>

    @PATCH("api/v1/staff/{userId}/deactivate")
    suspend fun deactivateStaff(
        @Header("Authorization") bearer: String,
        @Path("userId") userId: String
    ): Map<String, Any>

    @POST("api/v1/staff")
    suspend fun createStaff(
        @Header("Authorization") bearer: String,
        @Body request: StaffCreateRequest
    ): StaffCreatedRecord
}
