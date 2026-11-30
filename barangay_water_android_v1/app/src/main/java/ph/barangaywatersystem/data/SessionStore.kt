package ph.barangaywatersystem.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores only the access token and username, encrypted with an Android Keystore
 * AES-GCM key. Passwords are never persisted. If encryption/decryption fails,
 * callers should require a fresh login rather than falling back to plaintext.
 */
class SessionStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun save(accessToken: String, username: String) {
        require(accessToken.isNotBlank())
        require(username.isNotBlank())
        val encrypted = encrypt(accessToken)
        preferences.edit()
            .putString(KEY_TOKEN, Base64.encodeToString(encrypted.first, Base64.NO_WRAP))
            .putString(KEY_IV, Base64.encodeToString(encrypted.second, Base64.NO_WRAP))
            .putString(KEY_USERNAME, username)
            .apply()
    }

    fun accessToken(): String? {
        val cipherText = preferences.getString(KEY_TOKEN, null) ?: return null
        val iv = preferences.getString(KEY_IV, null) ?: return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            String(cipher.doFinal(Base64.decode(cipherText, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (_: Exception) {
            clear()
            null
        }
    }

    fun username(): String? = preferences.getString(KEY_USERNAME, null)

    /** Supabase refresh token, encrypted independently with Android Keystore AES-GCM. */
    fun saveSupabaseSession(accessToken: String, refreshToken: String, userId: String, username: String, associationId: String?) {
        require(accessToken.isNotBlank() && refreshToken.isNotBlank() && userId.isNotBlank())
        val access = encrypt(accessToken)
        val refresh = encrypt(refreshToken)
        val previousAssociation = preferences.getString(KEY_ASSOCIATION_ID, null)
        val previousUserId = preferences.getString(KEY_USER_ID, null)
        val editor = preferences.edit()
            .putString(KEY_TOKEN, Base64.encodeToString(access.first, Base64.NO_WRAP))
            .putString(KEY_IV, Base64.encodeToString(access.second, Base64.NO_WRAP))
            .putString(KEY_REFRESH_TOKEN, Base64.encodeToString(refresh.first, Base64.NO_WRAP))
            .putString(KEY_REFRESH_IV, Base64.encodeToString(refresh.second, Base64.NO_WRAP))
            .putString(KEY_USER_ID, userId)
            .putString(KEY_USERNAME, username)
            .putString(KEY_ASSOCIATION_ID, associationId)
        if (previousAssociation != associationId || previousUserId != userId) editor.remove(KEY_DEVICE_ID)
        editor.apply()
    }

    fun refreshToken(): String? = decryptStored(KEY_REFRESH_TOKEN, KEY_REFRESH_IV)
    fun userId(): String? = preferences.getString(KEY_USER_ID, null)
    fun associationId(): String? = preferences.getString(KEY_ASSOCIATION_ID, null)
    fun deviceId(): String? = preferences.getString(KEY_DEVICE_ID, null)

    fun saveDeviceId(value: String) {
        require(value.isNotBlank())
        preferences.edit().putString(KEY_DEVICE_ID, value).apply()
    }

    private fun decryptStored(cipherKey: String, ivKey: String): String? {
        val cipherText = preferences.getString(cipherKey, null) ?: return null
        val iv = preferences.getString(ivKey, null) ?: return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            String(cipher.doFinal(Base64.decode(cipherText, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (_: Exception) {
            clear()
            null
        }
    }

    /** HTTPS API endpoint configured by the device owner; blank means backend is not configured. */
    fun apiBaseUrl(): String = preferences.getString(KEY_API_BASE_URL, "").orEmpty()

    fun saveApiBaseUrl(value: String) {
        preferences.edit().putString(KEY_API_BASE_URL, value).apply()
    }

    /** Stable per-install identifier used to enroll this app installation as a reading device. */
    fun deviceKey(): String {
        val existing = preferences.getString(KEY_DEVICE_KEY, null)
        if (!existing.isNullOrBlank()) return existing
        val generated = java.util.UUID.randomUUID().toString()
        preferences.edit().putString(KEY_DEVICE_KEY, generated).apply()
        return generated
    }

    fun clear() {
        preferences.edit().remove(KEY_TOKEN).remove(KEY_IV).remove(KEY_REFRESH_TOKEN).remove(KEY_REFRESH_IV)
            .remove(KEY_USER_ID).remove(KEY_ASSOCIATION_ID).remove(KEY_DEVICE_ID).remove(KEY_USERNAME).apply()
    }

    private fun encrypt(value: String): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        return cipher.doFinal(value.toByteArray(Charsets.UTF_8)) to cipher.iv
    }

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val PREFERENCES = "protected_staff_session"
        const val KEY_ALIAS = "bws_staff_session_aes_key"
        const val KEY_TOKEN = "encrypted_access_token"
        const val KEY_IV = "access_token_iv"
        const val KEY_USERNAME = "staff_username"
        const val KEY_REFRESH_TOKEN = "encrypted_refresh_token"
        const val KEY_REFRESH_IV = "refresh_token_iv"
        const val KEY_USER_ID = "supabase_user_id"
        const val KEY_ASSOCIATION_ID = "supabase_association_id"
        const val KEY_DEVICE_ID = "supabase_reading_device_id"
        const val KEY_API_BASE_URL = "api_base_url"
        const val KEY_DEVICE_KEY = "reading_device_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
