package ph.barangaywatersystem.network

import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * Builds the API client only for a configured HTTPS origin.
 * No HTTP fallback is permitted, including for development builds.
 */
object ApiClient {
    fun create(baseUrl: String): Retrofit {
        val normalized = baseUrl.trim()
        require(normalized.startsWith("https://", ignoreCase = true)) {
            "Configure the backend using an HTTPS URL."
        }
        require(normalized.endsWith("/")) {
            "The backend URL must end with '/'."
        }
        val parsed = java.net.URI(normalized)
        require(!parsed.host.isNullOrBlank() && parsed.userInfo == null) {
            "The backend URL is invalid."
        }

        val client = OkHttpClient.Builder().build()
        return Retrofit.Builder()
            .baseUrl(normalized)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }
}
