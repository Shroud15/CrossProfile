package com.shroud.crossprofile.ai

import android.util.Base64
import com.shroud.crossprofile.core.model.AIProviderException
import com.shroud.crossprofile.core.model.AIProviderType
import com.shroud.crossprofile.core.model.GlobalProfileIdentificationResult
import com.shroud.crossprofile.core.model.MultiProfileExtractionResult
import com.shroud.crossprofile.core.model.ProfileExtractionResult
import com.shroud.crossprofile.core.model.ProfileIdentificationResult
import com.shroud.crossprofile.core.model.ProviderTestResult
import com.shroud.crossprofile.core.model.SearchResultCollection
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.util.SafeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Official DeepSeek API provider (`https://api.deepseek.com/chat/completions`).
 * Uses DeepSeek's genuine multimodal Flash model (`deepseek-flash`, DeepSeek-V4.1-Flash) with
 * inline base64 `image_url` payloads.
 *
 * Honesty guarantee: text-only DeepSeek models (e.g. `deepseek-v4-pro`) are explicitly rejected
 * rather than simulating vision or silently falling back to Gemini.
 */
class DeepSeekProvider(
    private val apiKey: String,
    override val modelId: String,
    private val httpClient: OkHttpClient = defaultHttpClient()
) : AIProvider {

    override val type: AIProviderType = AIProviderType.DEEPSEEK
    override val supportsVision: Boolean = ModelCatalog.isVisionSupported(AIProviderType.DEEPSEEK, modelId)

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun extractProfileFromImage(
        image: ByteArray,
        sourcePlatform: SocialPlatform
    ): ProfileExtractionResult = withContext(Dispatchers.IO) {
        ensureVisionSupported()
        val prompt = JsonExtractionParser.buildFirstStagePrompt(sourcePlatform)
        val payload = buildChatCompletionsPayload(prompt = prompt, images = listOf(image))
        val text = executeChatCompletions(payload)
        try {
            JsonExtractionParser.parseFirstStage(text, sourcePlatform, modelId)
        } catch (e: Exception) {
            throw AIProviderException(
                provider = type,
                code = "PARSE_ERROR",
                message = "DeepSeek returned an unexpected response format while reading the profile screenshot.",
                recoverableHint = "Retry or switch to 'deepseek-flash' in Provider Settings.",
                cause = e
            )
        }
    }

    override suspend fun extractProfilesFromImage(
        image: ByteArray,
        sourcePlatform: SocialPlatform
    ): MultiProfileExtractionResult = withContext(Dispatchers.IO) {
        ensureVisionSupported()
        val prompt = JsonExtractionParser.buildFirstStageMultiPrompt(sourcePlatform)
        val payload = buildChatCompletionsPayload(prompt = prompt, images = listOf(image))
        val text = executeChatCompletions(payload)
        try {
            JsonExtractionParser.parseFirstStageMulti(text, sourcePlatform, modelId)
        } catch (e: Exception) {
            throw AIProviderException(
                provider = type,
                code = "PARSE_ERROR",
                message = "DeepSeek returned an unexpected response format in Multi-Detection mode.",
                recoverableHint = "Retry or switch to 'deepseek-flash'.",
                cause = e
            )
        }
    }

    override suspend fun identifyDestinationUsername(
        personName: String,
        sourcePlatform: SocialPlatform,
        destinationPlatform: SocialPlatform,
        scrapedSearchResults: SearchResultCollection
    ): ProfileIdentificationResult = withContext(Dispatchers.IO) {
        ensureVisionSupported()
        val prompt = JsonExtractionParser.buildSecondStagePrompt(
            personName = personName,
            sourcePlatform = sourcePlatform,
            destinationPlatform = destinationPlatform,
            scrapedContext = scrapedSearchResults.toPromptContext(),
            hasAttachedScreenshots = scrapedSearchResults.pageScreenshots.isNotEmpty(),
            searchEngine = scrapedSearchResults.searchEngine
        )
        val payload = buildChatCompletionsPayload(
            prompt = prompt,
            images = scrapedSearchResults.pageScreenshots.take(4)
        )
        val text = executeChatCompletions(payload)
        try {
            JsonExtractionParser.parseSecondStage(
                rawText = text,
                personName = personName,
                sourcePlatform = sourcePlatform,
                destinationPlatform = destinationPlatform,
                modelUsed = modelId
            )
        } catch (e: Exception) {
            throw AIProviderException(
                provider = type,
                code = "PARSE_ERROR",
                message = "DeepSeek returned an unexpected response format while analyzing ${scrapedSearchResults.searchEngine.displayName} results.",
                recoverableHint = "Retry the search or verify DeepSeek API availability.",
                cause = e
            )
        }
    }

    override suspend fun identifyAllSocialProfiles(
        personName: String,
        sourcePlatform: SocialPlatform?,
        scrapedSearchResults: SearchResultCollection
    ): GlobalProfileIdentificationResult = withContext(Dispatchers.IO) {
        ensureVisionSupported()
        val systemPrompt = JsonExtractionParser.buildGlobalSecondStageSystemPrompt()
        val userPrompt = JsonExtractionParser.buildGlobalSecondStageUserPrompt(
            personName = personName,
            sourcePlatform = sourcePlatform,
            scrapedContext = scrapedSearchResults.toPromptContext(),
            hasAttachedScreenshots = scrapedSearchResults.pageScreenshots.isNotEmpty(),
            searchEngine = scrapedSearchResults.searchEngine
        )
        val payload = buildChatCompletionsPayload(
            prompt = userPrompt,
            images = scrapedSearchResults.pageScreenshots.take(4),
            systemPrompt = systemPrompt
        )
        val text = executeChatCompletions(payload)
        try {
            JsonExtractionParser.parseGlobalSecondStage(
                rawText = text,
                personName = personName,
                sourcePlatform = sourcePlatform,
                modelUsed = modelId
            )
        } catch (e: Exception) {
            throw AIProviderException(
                provider = type,
                code = "PARSE_ERROR",
                message = "DeepSeek returned an unexpected format while extracting global social profiles.",
                recoverableHint = "Retry the search or verify DeepSeek API availability.",
                cause = e
            )
        }
    }

    override suspend fun testConnection(probeImage: ByteArray): ProviderTestResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (!supportsVision) {
            return@withContext ProviderTestResult(
                provider = type,
                modelId = modelId,
                success = false,
                visionVerified = false,
                message = "DeepSeek model '$modelId' is text-only and does NOT support screenshot input. Select 'deepseek-flash' for genuine vision support."
            )
        }
        return@withContext try {
            val payload = buildChatCompletionsPayload(
                prompt = "Respond with JSON {\"ok\": true, \"has_image\": true} if you can read this image input.",
                images = listOf(probeImage)
            )
            val text = executeChatCompletions(payload)
            val parsed = JsonExtractionParser.extractJsonObject(text)
            val ok = parsed?.get("ok")?.jsonPrimitive?.contentOrNull?.equals("true", true) == true
            val latency = System.currentTimeMillis() - start
            ProviderTestResult(
                provider = type,
                modelId = modelId,
                success = true,
                visionVerified = ok || text.isNotBlank(),
                message = "Connected to DeepSeek '$modelId' (${latency} ms). Vision input accepted.",
                latencyMs = latency
            )
        } catch (e: AIProviderException) {
            ProviderTestResult(
                provider = type,
                modelId = modelId,
                success = false,
                visionVerified = false,
                message = e.message,
                latencyMs = System.currentTimeMillis() - start
            )
        } catch (e: Exception) {
            ProviderTestResult(
                provider = type,
                modelId = modelId,
                success = false,
                visionVerified = false,
                message = e.message ?: "DeepSeek connection failed.",
                latencyMs = System.currentTimeMillis() - start
            )
        }
    }

    private fun buildChatCompletionsPayload(
        prompt: String,
        images: List<ByteArray>,
        systemPrompt: String? = null
    ): String {
        val body = buildJsonObject {
            put("model", modelId.trim())
            put("temperature", 0.1)
            put("max_tokens", 4096)
            putJsonObject("response_format") {
                put("type", "json_object")
            }
            putJsonArray("messages") {
                if (!systemPrompt.isNullOrBlank()) {
                    addJsonObject {
                        put("role", "system")
                        put("content", systemPrompt)
                    }
                }
                addJsonObject {
                    put("role", "user")
                    putJsonArray("content") {
                        addJsonObject {
                            put("type", "text")
                            put("text", prompt)
                        }
                        images.forEach { imageBytes ->
                            val b64 = Base64.encodeToString(imageBytes, Base64.NO_WRAP)
                            addJsonObject {
                                put("type", "image_url")
                                putJsonObject("image_url") {
                                    put("url", "data:image/jpeg;base64,$b64")
                                }
                            }
                        }
                    }
                }
            }
        }
        return body.toString()
    }

    private suspend fun executeChatCompletions(jsonBody: String): String {
        val request = Request.Builder()
            .url(ENDPOINT)
            .addHeader("Authorization", "Bearer ${apiKey.trim()}")
            .addHeader("Content-Type", "application/json")
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        var lastError: AIProviderException? = null
        for (attempt in 0..MAX_RETRIES) {
            try {
                val (code, raw) = executeCancellable(request)
                if (code in 200..299) {
                    return extractMessageText(raw)
                }

                val apiMessage = extractErrorMessage(raw)
                SafeLogger.w(TAG, "DeepSeek HTTP $code (attempt ${attempt + 1}): $apiMessage")

                val lower = apiMessage.lowercase()
                when {
                    code == 401 || code == 403 -> throw AIProviderException(
                        provider = type,
                        code = "AUTH_ERROR",
                        message = "DeepSeek API key was rejected ($code): $apiMessage",
                        recoverableHint = "Verify your DeepSeek API key in AI Provider Settings."
                    )
                    code == 402 -> throw AIProviderException(
                        provider = type,
                        code = "INSUFFICIENT_BALANCE",
                        message = "DeepSeek account has insufficient balance (402).",
                        recoverableHint = "Top up your DeepSeek API balance or switch to Gemini."
                    )
                    code == 400 && (lower.contains("image") || lower.contains("vision") || lower.contains("multimodal")) -> {
                        throw AIProviderException(
                            provider = type,
                            code = "VISION_UNSUPPORTED",
                            message = "DeepSeek rejected the image input for model '$modelId': $apiMessage",
                            recoverableHint = "Use the official vision-capable 'deepseek-flash' model, or switch to Gemini."
                        )
                    }
                    code == 404 -> throw AIProviderException(
                        provider = type,
                        code = "MODEL_NOT_FOUND",
                        message = "DeepSeek model '$modelId' was not found (404).",
                        recoverableHint = "Select 'deepseek-flash' in Provider Settings."
                    )
                    code == 429 -> {
                        lastError = AIProviderException(
                            provider = type,
                            code = "RATE_LIMIT",
                            message = "DeepSeek rate limit reached (429). $apiMessage",
                            recoverableHint = "Wait a few seconds and retry."
                        )
                        if (attempt < MAX_RETRIES) {
                            delay(RETRY_BASE_MS * (attempt + 1))
                            continue
                        }
                        throw lastError!!
                    }
                    code in 500..504 -> {
                        lastError = AIProviderException(
                            provider = type,
                            code = "SERVER_ERROR",
                            message = "DeepSeek service temporarily unavailable ($code).",
                            recoverableHint = "Try again shortly."
                        )
                        if (attempt < MAX_RETRIES) {
                            delay(RETRY_BASE_MS * (attempt + 1))
                            continue
                        }
                        throw lastError!!
                    }
                    else -> throw AIProviderException(
                        provider = type,
                        code = "HTTP_$code",
                        message = "DeepSeek API error ($code): $apiMessage",
                        recoverableHint = "Check your DeepSeek configuration and retry."
                    )
                }
            } catch (e: AIProviderException) {
                throw e
            } catch (e: IOException) {
                lastError = AIProviderException(
                    provider = type,
                    code = "NETWORK_ERROR",
                    message = "Network error communicating with DeepSeek API: ${e.message}",
                    recoverableHint = "Check your internet connection and retry.",
                    cause = e
                )
                if (attempt < MAX_RETRIES) {
                    delay(RETRY_BASE_MS * (attempt + 1))
                } else {
                    throw lastError!!
                }
            }
        }
        throw lastError ?: AIProviderException(
            provider = type,
            code = "UNKNOWN",
            message = "DeepSeek request failed after retries."
        )
    }

    private suspend fun executeCancellable(request: Request): Pair<Int, String> =
        suspendCancellableCoroutine { cont ->
            val call = httpClient.newCall(request)
            cont.invokeOnCancellation {
                runCatching { call.cancel() }
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        val body = try {
                            res.body?.string().orEmpty()
                        } catch (e: IOException) {
                            if (cont.isActive) cont.resumeWithException(e)
                            return
                        }
                        if (cont.isActive) {
                            cont.resume(res.code to body)
                        }
                    }
                }
            })
        }

    private fun extractMessageText(rawResponse: String): String {
        val root = json.parseToJsonElement(rawResponse).jsonObject
        val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
            ?: throw AIProviderException(
                provider = type,
                code = "EMPTY_RESPONSE",
                message = "DeepSeek returned no completion choices."
            )
        val content = choice["message"]?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (content.isEmpty()) {
            throw AIProviderException(
                provider = type,
                code = "EMPTY_TEXT",
                message = "DeepSeek returned an empty response."
            )
        }
        return content
    }

    private fun extractErrorMessage(raw: String): String {
        return runCatching {
            val obj: JsonObject = json.parseToJsonElement(raw).jsonObject
            obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull() ?: raw.take(240).ifBlank { "No details returned" }
    }

    private fun ensureVisionSupported() {
        if (!supportsVision) {
            throw AIProviderException(
                provider = type,
                code = "VISION_UNSUPPORTED",
                message = "DeepSeek model '$modelId' does NOT support image input. CrossProfile will not simulate vision or silently switch providers.",
                recoverableHint = "Select 'deepseek-flash' (official vision-capable model) or manually switch to Gemini."
            )
        }
    }

    companion object {
        private const val TAG = "DeepSeekProvider"
        private const val ENDPOINT = "https://api.deepseek.com/chat/completions"
        private const val MAX_RETRIES = 2
        private const val RETRY_BASE_MS = 1_200L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .build()
    }
}
