package ph.barangaywatersystem.network

import ph.barangaywatersystem.BuildConfig

/**
 * Set with -PBWS_API_BASE_URL=https://your-host/ when building the app.
 * Blank or non-HTTPS values intentionally prevent API client creation.
 */
object ApiConfiguration {
    const val BASE_URL: String = BuildConfig.BWS_API_BASE_URL
}
