package ph.barangaywatersystem.network

import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.GET
import okhttp3.ResponseBody
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Path

interface SupabaseStorageApi {
    @GET("storage/v1/object/authenticated/{bucket}/{objectPath}")
    suspend fun downloadPrivateObject(
        @Header("apikey") anonKey: String,
        @Header("Authorization") bearerToken: String,
        @Path(value = "bucket", encoded = true) bucket: String,
        @Path(value = "objectPath", encoded = true) objectPath: String
    ): ResponseBody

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
