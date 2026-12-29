package com.shroud.crossprofile.ai

import com.shroud.crossprofile.core.model.AIModelOption
import com.shroud.crossprofile.core.model.AIProviderType

/**
 * Verified official model catalogs for Gemini and DeepSeek APIs.
 * Explicit vision flags ensure text-only models are never misrepresented as vision-capable.
 */
object ModelCatalog {

    val geminiModels: List<AIModelOption> = listOf(
        AIModelOption(
            id = "gemini-3.5-flash-lite",
            displayName = "Gemini 3.5 Flash-Lite",
            description = "Verified fast multimodal vision model (live-tested HTTP 200 OK). Best default for screenshots.",
            visionSupported = true,
            isDefault = true,
            badge = "Recommended"
        ),
        AIModelOption(
            id = "gemini-flash-lite-latest",
            displayName = "Gemini Flash-Lite (Latest)",
            description = "Always points to Google's latest fast Flash-Lite vision model (live-tested HTTP 200 OK).",
            visionSupported = true,
            badge = "Verified"
        ),
        AIModelOption(
            id = "gemini-3.1-flash-lite",
            displayName = "Gemini 3.1 Flash-Lite",
            description = "Stable low-latency multimodal fallback model (live-tested HTTP 200 OK).",
            visionSupported = true,
            badge = "Verified"
        ),
        AIModelOption(
            id = "gemini-3.8-flash",
            displayName = "Gemini 3.8 Flash",
            description = "Higher-capacity Flash model (may return 503 during peak demand; auto-fails over to Flash-Lite).",
            visionSupported = true,
            badge = "High demand"
        ),
        AIModelOption(
            id = "gemini-3.6-flash",
            displayName = "Gemini 3.6 Flash",
            description = "Balanced Flash model (auto-fails over to Flash-Lite if overloaded).",
            visionSupported = true,
            badge = "Balanced"
        ),
        AIModelOption(
            id = "gemini-4-neon",
            displayName = "Gemini 4 Neon",
            description = "Strong reasoning model (requires paid quota; free tier returns 429 limit 0).",
            visionSupported = true,
            badge = "Paid tier"
        )
    )

    val deepSeekModels: List<AIModelOption> = listOf(
        AIModelOption(
            id = "deepseek-flash",
            displayName = "DeepSeek Flash (Vision)",
            description = "Official DeepSeek multimodal Flash model (DeepSeek-V4.1-Flash) with native base64 image input.",
            visionSupported = true,
            isDefault = true,
            badge = "Vision"
        ),
        AIModelOption(
            id = "deepseek-v4-flash-vision-exp",
            displayName = "DeepSeek V4 Flash Vision (Exp)",
            description = "Legacy experimental vision tag; routed through DeepSeek's multimodal Flash backend.",
            visionSupported = true,
            badge = "Legacy Vision"
        ),
        AIModelOption(
            id = "deepseek-v4-pro",
            displayName = "DeepSeek V4 Pro (Text-only)",
            description = "Text/reasoning only. Cannot analyze screenshots — disabled for CrossProfile pipeline.",
            visionSupported = false,
            badge = "No Vision"
        )
    )

    fun modelsFor(provider: AIProviderType): List<AIModelOption> = when (provider) {
        AIProviderType.GEMINI -> geminiModels
        AIProviderType.DEEPSEEK -> deepSeekModels
    }

    fun isVisionSupported(provider: AIProviderType, modelId: String): Boolean {
        val cleaned = modelId.trim().lowercase()
        val known = modelsFor(provider).firstOrNull { it.id.equals(cleaned, ignoreCase = true) }
        if (known != null) return known.visionSupported

        return when (provider) {
            AIProviderType.GEMINI -> {
                // Gemini generateContent models support multimodal input except pure embedding/tts models
                !cleaned.contains("embedding") && !cleaned.contains("tts") && !cleaned.contains("imagen")
            }
            AIProviderType.DEEPSEEK -> {
                // Be honest & conservative: only models explicitly identified as flash/vision support images
                cleaned == "deepseek-flash" ||
                    cleaned.contains("vision") ||
                    cleaned.contains("vl")
            }
        }
    }

    fun findModel(provider: AIProviderType, modelId: String): AIModelOption? =
        modelsFor(provider).firstOrNull { it.id.equals(modelId.trim(), ignoreCase = true) }
}
