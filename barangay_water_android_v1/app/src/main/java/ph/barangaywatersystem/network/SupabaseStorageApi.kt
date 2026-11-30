package ph.barangaywatersystem.network

import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Path

interface SupabaseStorageApi {
    @Headers("x-upsert: false")
    @POST("storage/v1/object/{bucket}/{objectPath}")
    suspend fun uploadPrivateObject(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Header("Content-Type") contentType: String,
        @Path(value = "bucket", encoded = true) bucket: String,
        @Path(value = "objectPath", encoded = true) objectPath: String,
        @Body body: RequestBody
    ): Map<String, Any?>
}
