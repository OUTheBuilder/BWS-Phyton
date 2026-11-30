package ph.barangaywatersystem.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.Header
import retrofit2.http.POST

data class SaveReadingScheduleRequest(
    val p_association_id: String,
    val p_schedule_name: String,
    val p_day_of_month: Int?,
    val p_interval_days: Int?,
    val p_starts_on: String
)

data class AssignReaderRouteRequest(
    val p_association_id: String,
    val p_reader_user_id: String,
    val p_consumer_ids: List<String>
)

data class CreateReadingRequest(
    val p_association_id: String,
    val p_consumer_id: String?,
    val p_task_description: String
)

data class CompleteReadingRequest(
    val p_request_id: String,
    val p_note: String? = null
)

data class SupabaseRouteStaff(val id:String,val username:String,val first_name:String,val last_name:String,val role:String?)
data class SupabaseRouteConsumer(val id:String,val account_number:String,val first_name:String,val last_name:String,val status:String)

data class SupabaseReadingSchedule(
    val id:String,val schedule_name:String,val day_of_month:Int?,val interval_days:Int?,
    val starts_on:String,val is_active:Boolean,val updated_at:String
)

/** Authenticated RPCs for association schedules, ordered reader routes and reading requests. */
interface SupabaseReadingManagementApi {
    @GET("rest/v1/association_staff_directory")
    suspend fun listRouteStaff(
        @Header("apikey") anonKey:String,@Header("Authorization") bearerToken:String,
        @Query("select") select:String = "id,username,first_name,last_name,role",
        @Query("association_id") associationFilter:String,@Query("order") order:String = "first_name.asc"
    ):List<SupabaseRouteStaff>

    @GET("rest/v1/consumers")
    suspend fun listRouteConsumers(
        @Header("apikey") anonKey:String,@Header("Authorization") bearerToken:String,
        @Query("select") select:String = "id,account_number,first_name,last_name,status",
        @Query("association_id") associationFilter:String,@Query("status") statusFilter:String = "eq.active",
        @Query("order") order:String = "account_number.asc"
    ):List<SupabaseRouteConsumer>

    @GET("rest/v1/association_reading_schedules")
    suspend fun listSchedules(
        @Header("apikey") anonKey:String,@Header("Authorization") bearerToken:String,
        @Query("select") select:String = "id,schedule_name,day_of_month,interval_days,starts_on,is_active,updated_at",
        @Query("association_id") associationFilter:String,@Query("order") order:String = "updated_at.desc"
    ):List<SupabaseReadingSchedule>

    @POST("rest/v1/rpc/save_association_reading_schedule")
    suspend fun saveSchedule(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: SaveReadingScheduleRequest
    ): String

    @POST("rest/v1/rpc/assign_reader_consumer_route")
    suspend fun assignRoute(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: AssignReaderRouteRequest
    ): Int

    @POST("rest/v1/rpc/create_meter_reading_request")
    suspend fun createReadingRequest(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: CreateReadingRequest
    ): String

    @POST("rest/v1/rpc/complete_meter_reading_request")
    suspend fun completeReadingRequest(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Body request: CompleteReadingRequest
    )
}
