package ph.barangaywatersystem.network

import retrofit2.http.Body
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

/** Authenticated RPCs for association schedules, ordered reader routes and reading requests. */
interface SupabaseReadingManagementApi {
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
