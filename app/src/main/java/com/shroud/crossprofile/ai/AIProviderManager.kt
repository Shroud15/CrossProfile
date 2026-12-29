package com.shroud.crossprofile.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.shroud.crossprofile.core.model.AIProviderException
import com.shroud.crossprofile.core.model.AIProviderType
import com.shroud.crossprofile.core.model.ProviderTestResult
import com.shroud.crossprofile.core.preferences.AppPreferences
import com.shroud.crossprofile.core.security.SecureCredentialStore
import com.shroud.crossprofile.core.util.ImageUtils
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Resolves and instantiates the user's selected [AIProvider].
 * Each identification run calls [resolveActiveProvider] once and reuses that exact instance
 * for both AI Call 1 and AI Call 2 so providers are never switched mid-workflow.
 */
class AIProviderManager(
    private val credentialStore: SecureCredentialStore,
    private val preferences: AppPreferences
) {
    private val sharedHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(22, TimeUnit.SECONDS)
        .writeTimeout(22, TimeUnit.SECONDS)
        .callTimeout(26, TimeUnit.SECONDS)
        .build()

    private val _lastTestResults = MutableStateFlow<Map<AIProviderType, ProviderTestResult>>(emptyMap())
    val lastTestResults: StateFlow<Map<AIProviderType, ProviderTestResult>> = _lastTestResults.asStateFlow()

    suspend fun resolveActiveProvider(): AIProvider {
        val prefs = preferences.current()
        return createProvider(prefs.selectedProvider, prefs.activeModelId())
    }

    fun createProvider(type: AIProviderType, modelId: String): AIProvider {
        val apiKey = credentialStore.getApiKey(type)
            ?: throw AIProviderException(
                provider = type,
                code = "MISSING_API_KEY",
                message = "No ${type.displayName} API key is configured.",
                recoverableHint = "Open AI Providers and save your ${type.shortName} API key first."
            )

        return when (type) {
            AIProviderType.GEMINI -> GeminiProvider(apiKey = apiKey, modelId = modelId, httpClient = sharedHttpClient)
            AIProviderType.DEEPSEEK -> DeepSeekProvider(apiKey = apiKey, modelId = modelId, httpClient = sharedHttpClient)
        }
    }

    suspend fun testProvider(type: AIProviderType, modelId: String): ProviderTestResult {
        val provider = try {
            createProvider(type, modelId)
        } catch (e: AIProviderException) {
            return ProviderTestResult(
                provider = type,
                modelId = modelId,
                success = false,
                visionVerified = false,
                message = e.message
            ).also { storeTestResult(type, it) }
        }

        val probeBytes = createTinyProbeImage()
        val result = provider.testConnection(probeBytes)
        storeTestResult(type, result)
        return result
    }

    private fun storeTestResult(type: AIProviderType, result: ProviderTestResult) {
        _lastTestResults.value = _lastTestResults.value + (type to result)
    }

    suspend fun discoverGeminiModels(): Result<List<String>> {
        val apiKey = credentialStore.getApiKey(AIProviderType.GEMINI)
            ?: return Result.failure(IllegalStateException("Save your Gemini API key first."))
        return runCatching { GeminiProvider.fetchAvailableModelIds(apiKey, sharedHttpClient) }
    }

    private fun createTinyProbeImage(): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(103, 80, 164))
        return try {
            ImageUtils.bitmapToCompressedJpeg(bitmap, maxDimension = 64, quality = 85)
        } finally {
            bitmap.recycle()
        }
    }
}
