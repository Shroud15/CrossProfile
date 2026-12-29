package com.shroud.crossprofile.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.shroud.crossprofile.core.model.AIProviderType
import com.shroud.crossprofile.core.util.SafeLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores Gemini & DeepSeek API keys encrypted at rest with an Android Keystore AES-256-GCM key.
 * Keys are never hardcoded, never logged, and excluded from cloud backup / device transfer.
 *
 * Production note: API keys stored inside any client device can still be extracted by a determined
 * attacker with root access or runtime instrumentation. For large-scale production distribution,
 * route requests through a backend proxy you control.
 */
class SecureCredentialStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _configuredProviders = MutableStateFlow(readConfiguredSet())
    val configuredProviders: StateFlow<Set<AIProviderType>> = _configuredProviders.asStateFlow()

    fun saveApiKey(provider: AIProviderType, rawKey: String) {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            deleteApiKey(provider)
            return
        }
        val secretKey = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(trimmed.toByteArray(StandardCharsets.UTF_8))

        val encodedIv = Base64.encodeToString(iv, Base64.NO_WRAP)
        val encodedData = Base64.encodeToString(ciphertext, Base64.NO_WRAP)

        prefs.edit()
            .putString(ivKey(provider), encodedIv)
            .putString(dataKey(provider), encodedData)
            .apply()

        _configuredProviders.value = readConfiguredSet()
        SafeLogger.i(TAG, "Saved encrypted API key for ${provider.name} (length=${trimmed.length})")
    }

    fun getApiKey(provider: AIProviderType): String? {
        val encodedIv = prefs.getString(ivKey(provider), null) ?: return null
        val encodedData = prefs.getString(dataKey(provider), null) ?: return null
        return try {
            val secretKey = getOrCreateSecretKey()
            val iv = Base64.decode(encodedIv, Base64.NO_WRAP)
            val ciphertext = Base64.decode(encodedData, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8).takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            SafeLogger.e(TAG, "Failed to decrypt API key for ${provider.name}", e)
            null
        }
    }

    fun hasApiKey(provider: AIProviderType): Boolean =
        !prefs.getString(dataKey(provider), null).isNullOrBlank() &&
            !prefs.getString(ivKey(provider), null).isNullOrBlank()

    fun getMaskedKey(provider: AIProviderType): String? {
        val key = getApiKey(provider) ?: return null
        return when {
            key.length <= 8 -> "••••••••"
            else -> "${key.take(4)}••••••${key.takeLast(4)}"
        }
    }

    fun deleteApiKey(provider: AIProviderType) {
        prefs.edit()
            .remove(ivKey(provider))
            .remove(dataKey(provider))
            .apply()
        _configuredProviders.value = readConfiguredSet()
        SafeLogger.i(TAG, "Deleted stored API key for ${provider.name}")
    }

    fun clearAll() {
        prefs.edit().clear().apply()
        _configuredProviders.value = emptySet()
        SafeLogger.i(TAG, "Cleared all stored API keys")
    }

    private fun readConfiguredSet(): Set<AIProviderType> =
        AIProviderType.entries.filter { hasApiKey(it) }.toSet()

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun ivKey(provider: AIProviderType) = "iv_${provider.name.lowercase()}"
    private fun dataKey(provider: AIProviderType) = "data_${provider.name.lowercase()}"

    companion object {
        private const val TAG = "SecureCredentialStore"
        private const val PREFS_NAME = "crossprofile_secure_credentials"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "crossprofile_api_key_master"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}
