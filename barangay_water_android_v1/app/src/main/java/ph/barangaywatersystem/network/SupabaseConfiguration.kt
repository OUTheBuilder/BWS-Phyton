package ph.barangaywatersystem.network

import ph.barangaywatersystem.BuildConfig

/** Supabase Android configuration. Only the public anon key belongs in the APK. */
object SupabaseConfiguration {
    val projectUrl: String = BuildConfig.BWS_SUPABASE_URL.trim()
    val anonKey: String = BuildConfig.BWS_SUPABASE_ANON_KEY.trim()

    fun isConfigured(): Boolean =
        projectUrl.startsWith("https://", ignoreCase = true) &&
            projectUrl.endsWith("/") &&
            anonKey.isNotBlank() &&
            runCatching { java.net.URI(projectUrl).host?.isNotBlank() == true }.getOrDefault(false)
}
