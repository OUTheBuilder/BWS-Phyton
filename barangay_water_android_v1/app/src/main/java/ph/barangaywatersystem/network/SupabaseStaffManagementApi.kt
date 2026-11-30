package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

data class SupabaseAssociationRole(val id: String, val name: String)
data class SupabasePermission(val code: String, val description: String)
data class SupabaseRolePermissionJoin(val permissions: SupabasePermission?)
data class SupabaseStaffDirectoryRecord(
    val id: String,val username: String,val first_name: String,val middle_name: String?,
    val last_name: String,val role: String?,val is_active: Boolean,val must_change_password: Boolean
) {
    fun toAssociationStaffRecord() = AssociationStaffRecord(
        id=id,username=username,first_name=first_name,middle_name=middle_name,last_name=last_name,
        role=role.orEmpty(),is_active=is_active,must_change_password=must_change_password
    )
}
data class CreateSupabaseRoleRequest(val p_association_id: String,val p_role_name: String)
data class ReplaceSupabaseRolePermissionsRequest(
    val p_association_id: String,val p_role_id: String,val p_permission_codes: List<String>
)
data class DeactivateSupabaseStaffRequest(val p_association_id: String,val p_staff_user_id: String)
data class ProvisionSupabaseStaffRequest(
    val association_id: String,val role_id: String,val email: String,val temporary_password: String,
    val first_name: String,val middle_name: String?,val last_name: String,val username: String
)
data class ProvisionSupabaseStaffResponse(
    val user_id: String,val email: String,val association_id: String,val role_id: String,
    val must_change_password: Boolean,val message: String
)

interface SupabaseStaffManagementApi {
    @GET("rest/v1/roles")
    suspend fun listRoles(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,name",@Query("scope") scopeFilter: String = "eq.association",
        @Query("association_id") associationFilter: String,@Query("order") order: String = "name.asc"
    ): List<SupabaseAssociationRole>

    @GET("rest/v1/permissions")
    suspend fun permissionCatalog(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Query("select") select: String = "code,description",@Query("order") order: String = "code.asc"
    ): List<SupabasePermission>

    @GET("rest/v1/role_permissions")
    suspend fun getRolePermissions(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Query("select") select: String = "permissions(code)",@Query("role_id") roleFilter: String
    ): List<SupabaseRolePermissionJoin>

    @GET("rest/v1/association_staff_directory")
    suspend fun listStaff(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,username,first_name,middle_name,last_name,role,is_active,must_change_password",
        @Query("association_id") associationFilter: String
    ): List<SupabaseStaffDirectoryRecord>

    @POST("rest/v1/rpc/create_association_role")
    suspend fun createRole(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Body request: CreateSupabaseRoleRequest
    ): String

    @POST("rest/v1/rpc/replace_association_role_permissions")
    suspend fun replaceRolePermissions(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Body request: ReplaceSupabaseRolePermissionsRequest
    ): Map<String, Any?>

    @POST("rest/v1/rpc/deactivate_association_staff")
    suspend fun deactivateStaff(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Body request: DeactivateSupabaseStaffRequest
    )

    @POST("functions/v1/provision-staff")
    suspend fun provisionStaff(
        @Header("apikey") anonKey: String,@Header("Authorization") bearerToken: String,
        @Body request: ProvisionSupabaseStaffRequest
    ): ProvisionSupabaseStaffResponse
}
