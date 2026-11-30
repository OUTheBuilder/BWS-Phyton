package ph.barangaywatersystem.network

import ph.barangaywatersystem.data.SessionStore

/**
 * Supabase-backed sign-in/session adapter. No password is persisted.
 * Multi-association accounts must explicitly select an active association.
 */
data class SupabaseLoginResult(
    val profile: StaffProfile,
    val associations: List<SupabaseAssociationChoice>
)

class SupabaseSessionRepository(
    private val sessions: SessionStore
) {
    private fun api(): SupabaseAuthApi {
        check(SupabaseConfiguration.isConfigured()) {
            "Supabase URL or public anon key is not configured in this build."
        }
        return ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseAuthApi::class.java)
    }

    suspend fun signIn(email: String, password: String): SupabaseLoginResult {
        require(email.isNotBlank() && password.isNotEmpty()) { "Enter your email and password." }
        val client = api()
        val auth = client.signIn(
            SupabaseConfiguration.anonKey,
            SupabasePasswordGrantRequest(email.trim(), password)
        )
        val user = auth.user
        val bearer = "Bearer ${auth.access_token}"
        val profileRows = client.getProfile(
            SupabaseConfiguration.anonKey, bearer, userIdFilter = "eq.${user.id}"
        )
        val row = profileRows.singleOrNull() ?: error("Your Supabase user profile is missing or duplicated. Ask an administrator to provision your account.")
        check(row.is_active) { "This account is inactive. Contact your association administrator." }
        val memberships = client.getActiveMemberships(
            SupabaseConfiguration.anonKey, bearer, userIdFilter = "eq.${user.id}"
        )
        if (row.account_type != "platform_admin" && memberships.isEmpty()) {
            error("Your account has no active association membership.")
        }
        val associations = if (memberships.isEmpty()) emptyList() else client.getAssociationChoices(
            SupabaseConfiguration.anonKey, bearer,
            idFilter = "in.(" + memberships.joinToString(",") { it.association_id } + ")"
        )
        val associationId = memberships.singleOrNull()?.association_id
        sessions.saveSupabaseSession(
            auth.access_token, auth.refresh_token, user.id,
            user.email ?: row.username ?: user.id,
            associationId
        )
        return SupabaseLoginResult(row.toStaffProfile(associationId), associations)
    }

    suspend fun restoreSession(): StaffProfile? {
        val oldAccess = sessions.accessToken() ?: return null
        val oldRefresh = sessions.refreshToken()
        val client = api()
        val auth = if (!oldRefresh.isNullOrBlank()) {
            runCatching {
                client.refresh(SupabaseConfiguration.anonKey, SupabaseRefreshGrantRequest(oldRefresh))
            }.getOrNull()
        } else null
        val access = auth?.access_token ?: oldAccess
        val user = runCatching {
            client.currentUser(SupabaseConfiguration.anonKey, "Bearer $access")
        }.getOrElse {
            sessions.clear()
            return null
        }
        val profileRows = client.getProfile(
            SupabaseConfiguration.anonKey, "Bearer $access", userIdFilter = "eq.${user.id}"
        )
        val row = profileRows.singleOrNull() ?: run {
            sessions.clear()
            return null
        }
        if (!row.is_active) {
            sessions.clear()
            return null
        }
        val memberships = client.getActiveMemberships(
            SupabaseConfiguration.anonKey, "Bearer $access", userIdFilter = "eq.${user.id}"
        )
        if (row.account_type != "platform_admin" && memberships.isEmpty()) {
            sessions.clear()
            return null
        }
        val previousSelection = sessions.associationId()
        val associationId = memberships.singleOrNull()?.association_id
            ?: previousSelection?.takeIf { selected -> memberships.any { it.association_id == selected } }
        if (auth != null) {
            sessions.saveSupabaseSession(
                auth.access_token, auth.refresh_token, user.id,
                user.email ?: row.username ?: user.id,
                associationId
            )
        }
        return row.toStaffProfile(associationId)
    }

    suspend fun changePassword(currentPassword: String, newPassword: String): StaffProfile {
        require(newPassword.length >= 12) { "Use a password with at least 12 characters." }
        val email = sessions.username()?.takeIf { it.contains("@") }
            ?: error("Your session does not contain the sign-in email. Sign in again.")
        val client = api()
        // Re-authenticate so the current-password field is genuinely checked.
        val auth = client.signIn(
            SupabaseConfiguration.anonKey,
            SupabasePasswordGrantRequest(email, currentPassword)
        )
        client.updatePassword(
            SupabaseConfiguration.anonKey,
            "Bearer ${auth.access_token}",
            SupabasePasswordUpdateRequest(newPassword)
        )
        client.markInitialPasswordChanged(
            SupabaseConfiguration.anonKey,
            "Bearer ${auth.access_token}"
        )
        val user = auth.user
        val rows = client.getProfile(
            SupabaseConfiguration.anonKey, "Bearer ${auth.access_token}",
            userIdFilter = "eq.${user.id}"
        )
        val row = rows.singleOrNull() ?: error("Profile could not be reloaded.")
        val memberships = client.getActiveMemberships(
            SupabaseConfiguration.anonKey, "Bearer ${auth.access_token}",
            userIdFilter = "eq.${user.id}"
        )
        val previousSelection = sessions.associationId()
        val associationId = memberships.singleOrNull()?.association_id
            ?: previousSelection?.takeIf { selected -> memberships.any { it.association_id == selected } }
        sessions.saveSupabaseSession(
            auth.access_token, auth.refresh_token, user.id, email, associationId
        )
        return row.toStaffProfile(associationId)
    }

    suspend fun loadAssociationChoices(): List<SupabaseAssociationChoice> {
        val userId = sessions.userId() ?: return emptyList()
        val token = sessions.accessToken() ?: return emptyList()
        val client = api()
        val memberships = client.getActiveMemberships(
            SupabaseConfiguration.anonKey, "Bearer $token", userIdFilter = "eq.$userId"
        )
        if (memberships.isEmpty()) return emptyList()
        return client.getAssociationChoices(
            SupabaseConfiguration.anonKey, "Bearer $token",
            idFilter = "in.(" + memberships.joinToString(",") { it.association_id } + ")"
        )
    }

    suspend fun selectAssociation(associationId: String) {
        val userId = sessions.userId() ?: error("Sign in again.")
        val token = sessions.accessToken() ?: error("Sign in again.")
        val client = api()
        val memberships = client.getActiveMemberships(
            SupabaseConfiguration.anonKey, "Bearer $token", userIdFilter = "eq.$userId"
        )
        if (memberships.none { it.association_id == associationId }) {
            error("This account is not an active member of the selected association.")
        }
        val email = sessions.username() ?: error("Sign in again.")
        val refresh = sessions.refreshToken() ?: error("Session refresh token missing. Sign in again.")
        sessions.saveSupabaseSession(token, refresh, userId, email, associationId)
    }

    suspend fun requestDeviceEnrollment(): String {
        val associationId = sessions.associationId()
            ?: error("This account has no selected association.")
        val userToken = sessions.accessToken() ?: error("Sign in again.")
        val client = api()
        val deviceId = client.requestDeviceEnrollment(
            SupabaseConfiguration.anonKey,
            "Bearer $userToken",
            SupabaseDeviceEnrollmentRequest(
                p_association_id = associationId,
                p_device_key = sessions.deviceKey(),
                p_device_name = android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
            )
        )
        val normalized = deviceId.trim().removePrefix("\"").removeSuffix("\"")
        require(normalized.matches(Regex("^[0-9a-fA-F-]{36}$"))) {
            "The server response did not contain a valid device ID."
        }
        sessions.saveDeviceId(normalized)
        return normalized
    }

    private fun SupabaseProfileRecord.toStaffProfile(associationId: String?) = StaffProfile(
        id = id,
        username = username.orEmpty(),
        first_name = first_name,
        middle_name = middle_name,
        last_name = last_name,
        account_type = account_type,
        association_id = associationId,
        consumer_id = consumer_id,
        must_change_password = must_change_password
    )
}
