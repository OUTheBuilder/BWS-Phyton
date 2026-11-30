package ph.barangaywatersystem.network

import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query

data class SupabaseConsumerRecord(
    val id: String,
    val association_id: String,
    val account_number: String,
    val first_name: String,
    val middle_name: String?,
    val last_name: String,
    val address: String,
    val sitio_purok: String?,
    val contact_number: String?,
    val status: String,
    val selfie_storage_path: String?
) {
    fun toConsumerRecord() = ConsumerRecord(
        id=id,association_id=association_id,account_number=account_number,
        first_name=first_name,middle_name=middle_name,last_name=last_name,
        address=address,sitio_purok=sitio_purok,contact_number=contact_number,
        status=status,has_selfie=!selfie_storage_path.isNullOrBlank()
    )
}

interface SupabaseConsumerManagementApi {
    @GET("rest/v1/consumers")
    suspend fun listConsumers(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Query("select") select: String = "id,association_id,account_number,first_name,middle_name,last_name,address,sitio_purok,contact_number,status,selfie_storage_path",
        @Query("association_id") associationFilter: String,
        @Query("order") order: String = "last_name.asc,first_name.asc",
        @Query("limit") limit: Int = 100
    ): List<SupabaseConsumerRecord>
}
