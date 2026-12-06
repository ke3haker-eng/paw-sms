package com.paw.sms.data.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores only the SHA-256 hash of the active pairing token inside EncryptedSharedPreferences
 * backed by the Android Keystore. Plaintext tokens are never persisted to disk.
 */
@Singleton
class TokenStorage @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "paw_bridge_security_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private val random = SecureRandom()

    @Volatile
    private var activePin: String? = null

    @Volatile
    private var pinExpiresAt: Long = 0L

    fun generatePairingPin(): String {
        val code = 100000 + random.nextInt(900000)
        val pin = code.toString()
        activePin = pin
        pinExpiresAt = System.currentTimeMillis() + 5 * 60 * 1000L
        return pin
    }

    fun getActivePinIfValid(): String? {
        val pin = activePin ?: return null
        return if (System.currentTimeMillis() <= pinExpiresAt) pin else null
    }

    fun verifyAndConsumePin(pin: String): Boolean {
        val current = activePin ?: return false
        if (System.currentTimeMillis() > pinExpiresAt) {
            activePin = null
            return false
        }
        val match = MessageDigest.isEqual(
            current.toByteArray(Charsets.UTF_8),
            pin.trim().toByteArray(Charsets.UTF_8)
        )
        if (match) {
            activePin = null
        }
        return match
    }

    /**
     * Generates a fresh 256-bit Bearer token, persists ONLY its SHA-256 hash,
     * and returns the raw token once to be handed to the paired dashboard.
     */
    fun issueNewToken(pairedClientName: String): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        val rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val tokenHash = sha256Hex(rawToken)
        prefs.edit()
            .putString(KEY_TOKEN_HASH, tokenHash)
            .putString(KEY_PAIRED_CLIENT, pairedClientName)
            .putLong(KEY_PAIRED_AT, System.currentTimeMillis())
            .apply()
        return rawToken
    }

    fun verifyToken(candidateToken: String?): Boolean {
        if (candidateToken.isNullOrBlank()) return false
        val storedHash = prefs.getString(KEY_TOKEN_HASH, null) ?: return false
        val candidateHash = sha256Hex(candidateToken.trim())
        return MessageDigest.isEqual(
            storedHash.toByteArray(Charsets.UTF_8),
            candidateHash.toByteArray(Charsets.UTF_8)
        )
    }

    fun isPaired(): Boolean = prefs.getString(KEY_TOKEN_HASH, null) != null

    fun getPairedClientName(): String? = prefs.getString(KEY_PAIRED_CLIENT, null)

    fun revokePairing() {
        activePin = null
        prefs.edit()
            .remove(KEY_TOKEN_HASH)
            .remove(KEY_PAIRED_CLIENT)
            .remove(KEY_PAIRED_AT)
            .apply()
    }

    fun isDeviceConfirmationRequired(): Boolean =
        prefs.getBoolean(KEY_REQUIRE_CONFIRMATION, true)

    fun setDeviceConfirmationRequired(required: Boolean) {
        prefs.edit().putBoolean(KEY_REQUIRE_CONFIRMATION, required).apply()
    }

    fun getBridgePort(): Int = prefs.getInt(KEY_BRIDGE_PORT, 8765)

    fun setBridgePort(port: Int) {
        prefs.edit().putInt(KEY_BRIDGE_PORT, port.coerceIn(1024, 65535)).apply()
    }

    fun getDefaultRegion(): String = prefs.getString(KEY_DEFAULT_REGION, "PS") ?: "PS"

    fun setDefaultRegion(region: String) {
        prefs.edit().putString(KEY_DEFAULT_REGION, region.uppercase().take(2)).apply()
    }

    fun isOnboardingCompleted(): Boolean =
        prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)

    fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, completed).apply()
    }

    companion object {
        private const val KEY_TOKEN_HASH = "pairing_token_sha256"
        private const val KEY_PAIRED_CLIENT = "paired_client_name"
        private const val KEY_PAIRED_AT = "paired_at"
        private const val KEY_REQUIRE_CONFIRMATION = "require_device_confirmation"
        private const val KEY_BRIDGE_PORT = "bridge_port"
        private const val KEY_DEFAULT_REGION = "default_region"
        private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"

        fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
