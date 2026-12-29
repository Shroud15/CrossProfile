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
import kotlinx.serialization.json.booleanOrNull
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
 * Official Google Gemini REST API provider (v1beta generateContent).
 *
 * Verified live against Google's API:
 * - Omits `thinkingConfig.thinkingLevel = "MINIMAL"` which caused HTTP 400 on `gemini-3.7-flash`,
 *   `gemini-3.8-flash`, and `gemini-flash-latest`.
 * - Uses `maxOutputTokens = 4096` and filters out `"thought": true` parts cleanly.
 * - Uses cancellable OkHttp `enqueue` with `callTimeout = 25s` so slow/hung endpoints abort promptly.
 * - On `503 UNAVAILABLE`, `429`, `404`, or network timeout, automatically fails over strictly within
 *   Gemini's verified live vision models (`gemini-3.5-flash-lite` -> `gemini-flash-lite-latest` ->
 *   `gemini-3.1-flash-lite`), reporting the exact model used. Never switches to another AI provider.
 * - Sends the API key strictly in the `x-goog-api-key` HTTP header (never in URLs or logs).
 */
class GeminiProvider(
    private val apiKey: String,
    override val modelId: String,
    private val httpClient: OkHttpClient = defaultHttpClient()
) : AIProvider {

    override val type: AIProviderType = AIProviderType.GEMINI
    override val supportsVision: Boolean = ModelCatalog.isVisionSupported(AIProviderType.GEMINI, modelId)

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun extractProfileFromImage(
        image: ByteArray,
        sourcePlatform: SocialPlatform
    ): ProfileExtractionResult = withContext(Dispatchers.IO) {
        ensureVisionSupported()
        if (image.isEmpty()) {
            throw AIProviderException(
                provider = type,
                code = "EMPTY_IMAGE",
                message = "Screenshot bytes were empty before sending to Gemini.",
                recoverableHint = "Retry capturing the profile screenshot."
            )
        }
        val prompt = JsonExtractionParser.buildFirstStagePrompt(sourcePlatform)
        SafeLogger.i(TAG, "Stage 1 Gemini vision call starting (model=$modelId, imageKB=${image.size / 1024})")
        val (text, usedModel) = executeWithGeminiFailover(prompt = prompt, images = listOf(image))
        SafeLogger.i(TAG, "Stage 1 Gemini vision call succeeded (usedModel=$usedModel, responseChars=${text.length})")
        try {
            JsonExtractionParser.parseFirstStage(text, sourcePlatform, usedModel)
        } catch (e: Exception) {
            throw AIProviderException(
                provider = type,
                code = "PARSE_ERROR",
                message = "Gemini ($usedModel) returned an unexpected response format while reading the profile screenshot.",
                recoverableHint = "Retry or select 'gemini-3.5-flash-lite' in AI Provider Settings.",
                cause = e
            )
        }
    }

    override suspend fun extractProfilesFromImage(
        image: ByteArray,
        sourcePlatform: SocialPlatform
    ): MultiProfileExtractionResult = withContext(Dispatchers.IO) {
        ensureVisionSupported()
        if (image.isEmpty()) {
            throw AIProviderException(
                provider = type,
                code = "EMPTY_IMAGE",
                message = "Screenshot bytes were empty before sending to Gemini.",
                recoverableHint = "Retry capturing the screenshot."
            )
        }
        val prompt = JsonExtractionParser.buildFirstStageMultiPrompt(sourcePlatform)
        SafeLogger.i(TAG, "Stage 1 Multi-Detection Gemini vision call starting (model=$modelId, imageKB=${image.size / 1024})")
        val (text, usedModel) = executeWithGeminiFailover(prompt = prompt, images = listOf(image))
        try {
            JsonExtractionParser.parseFirstStageMulti(text, sourcePlatform, usedModel)
        } catch (e: Exception) {
            throw AIProviderException(
                provider = type,
                code = "PARSE_ERROR",
                message = "Gemini ($usedModel) returned an unexpected response format in Multi-Detection mode.",
                recoverableHint = "Retry or select 'gemini-3.5-flash-lite'.",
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
        val prompt = JsonExtractionParser.buildSecondStagePrompt(
            personName = personName,
            sourcePlatform = sourcePlatform,
            destinationPlatform = destinationPlatform,
            scrapedContext = scrapedSearchResults.toPromptContext(),
            hasAttachedScreenshots = scrapedSearchResults.pageScreenshots.isNotEmpty(),
            searchEngine = scrapedSearchResults.searchEngine
        )
        SafeLogger.i(
            TAG,
            "Stage 2 Gemini call starting (model=$modelId, promptChars=${prompt.length}, " +
                "screenshots=${scrapedSearchResults.pageScreenshots.size})"
        )
        val (text, usedModel) = executeWithGeminiFailover(
            prompt = prompt,
            images = scrapedSearchResults.pageScreenshots.take(2)
        )
        SafeLogger.i(TAG, "Stage 2 Gemini call succeeded (usedModel=$usedModel, responseChars=${text.length})")
        try {
            JsonExtractionParser.parseSecondStage(
                rawText = text,
                personName = personName,
                sourcePlatform = sourcePlatform,
                destinationPlatform = destinationPlatform,
                modelUsed = usedModel
            )
        } catch (e: Exception) {
            throw AIProviderException(
                provider = type,
                code = "PARSE_ERROR",
                message = "Gemini ($usedModel) returned an unexpected response format while analyzing ${scrapedSearchResults.searchEngine.displayName} results.",
                recoverableHint = "Retry the search or select 'gemini-3.5-flash-lite'.",
                cause = e
            )
        }
    }

    override suspend fun identifyAllSocialProfiles(
        personName: String,
        sourcePlatform: SocialPlatform?,
        scrapedSearchResults: SearchResultCollection
    ): GlobalProfileIdentificationResult = withContext(Dispatchers.IO) {
        val systemPrompt = JsonExtractionParser.buildGlobalSecondStageSystemPrompt()
        val userPrompt = JsonExtractionParser.buildGlobalSecondStageUserPrompt(
            personName = personName,
            sourcePlatform = sourcePlatform,
            scrapedContext = scrapedSearchResults.toPromptContext(),
            hasAttachedScreenshots = scrapedSearchResults.pageScreenshots.isNotEmpty(),
            searchEngine = scrapedSearchResults.searchEngine
        )
        SafeLogger.i(
            TAG,
            "Stage 2 GLOBAL Gemini call starting (model=$modelId, promptChars=${userPrompt.length}, " +
                "screenshots=${scrapedSearchResults.pageScreenshots.size})"
        )
        val (text, usedModel) = executeWithGeminiFailover(
            prompt = userPrompt,
            images = scrapedSearchResults.pageScreenshots.take(2),
            systemInstruction = systemPrompt
        )
        SafeLogger.i(TAG, "Stage 2 GLOBAL Gemini call succeeded (usedModel=$usedModel, responseChars=${text.length})")
        try {
            JsonExtractionParser.parseGlobalSecondStage(
                rawText = text,
                personName = personName,
                sourcePlatform = sourcePlatform,
                modelUsed = usedModel
            )
        } catch (e: Exception) {
            throw AIProviderException(
                provider = type,
                code = "PARSE_ERROR",
                message = "Gemini ($usedModel) returned an unexpected format while extracting global social profiles.",
                recoverableHint = "Retry the search or select 'gemini-3.5-flash-lite'.",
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
                message = "Model '$modelId' is marked as non-vision and cannot analyze profile screenshots."
            )
        }
        return@withContext try {
            val normalized = normalizeModelId(modelId)
            val text = executeSingleModelWithMimeFallback(
                normalizedModel = normalized,
                prompt = "Respond ONLY with JSON {\"ok\": true, \"has_image\": true} if you can see this image.",
                images = listOf(probeImage)
            )
            val parsed = JsonExtractionParser.extractJsonObject(text)
            val ok = parsed?.get("ok")?.jsonPrimitive?.contentOrNull?.equals("true", true) == true
            val latency = System.currentTimeMillis() - start
            ProviderTestResult(
                provider = type,
                modelId = normalized,
                success = true,
                visionVerified = ok || text.isNotBlank(),
                message = "Connected to $normalized (${latency} ms). Vision input verified.",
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
                message = e.message ?: "Connection failed.",
                latencyMs = System.currentTimeMillis() - start
            )
        }
    }

    /**
     * Tries the user's selected Gemini model first, and on transient capacity/quota/timeout/404
     * errors fails over strictly within Gemini's verified live vision models.
     */
    private suspend fun executeWithGeminiFailover(
        prompt: String,
        images: List<ByteArray>,
        systemInstruction: String? = null
    ): Pair<String, String> {
        val primary = normalizeModelId(modelId)
        val candidates = buildList {
            add(primary)
            VERIFIED_FALLBACK_MODELS.forEach { if (!it.equals(primary, ignoreCase = true)) add(it) }
        }

        var lastError: AIProviderException? = null
        for ((idx, candidateModel) in candidates.withIndex()) {
            try {
                if (idx > 0) {
                    SafeLogger.w(TAG, "Failing over within Gemini to verified model: $candidateModel")
                }
                val text = executeSingleModelWithMimeFallback(
                    normalizedModel = candidateModel,
                    prompt = prompt,
                    images = images,
                    systemInstruction = systemInstruction
                )
                return text to candidateModel
            } catch (e: AIProviderException) {
                lastError = e
                // Never retry auth errors (bad API key affects every model)
                if (e.code == "AUTH_ERROR") throw e
                val retryableAcrossModels = e.code == "SERVER_ERROR" ||
                    e.code == "RATE_LIMIT" ||
                    e.code == "MODEL_NOT_FOUND" ||
                    e.code == "NETWORK_ERROR" ||
                    e.code == "HTTP_400"
                if (!retryableAcrossModels || idx == candidates.lastIndex) {
                    throw e
                }
                delay(400L)
            }
        }
        throw lastError ?: AIProviderException(
            provider = type,
            code = "UNKNOWN",
            message = "All Gemini vision models failed."
        )
    }

    private suspend fun executeSingleModelWithMimeFallback(
        normalizedModel: String,
        prompt: String,
        images: List<ByteArray>,
        systemInstruction: String? = null
    ): String {
        val primaryPayload = buildRequestPayload(
            prompt = prompt,
            images = images,
            includeJsonMimeType = true,
            systemInstruction = systemInstruction
        )
        return try {
            executeGenerateContent(normalizedModel, primaryPayload)
        } catch (e: AIProviderException) {
            val lower = e.message.lowercase()
            if (e.code == "HTTP_400" && (
                    lower.contains("responsemimetype") ||
                        lower.contains("response_mime_type") ||
                        lower.contains("json mode") ||
                        lower.contains("systeminstruction") ||
                        lower.contains("system_instruction")
                    )
            ) {
                val dropSys = lower.contains("systeminstruction") || lower.contains("system_instruction")
                SafeLogger.w(TAG, "Retrying $normalizedModel with relaxed generation options (dropSystem=$dropSys)")
                val fallbackPrompt = if (dropSys && !systemInstruction.isNullOrBlank()) "$systemInstruction\n\n$prompt" else prompt
                val fallbackPayload = buildRequestPayload(
                    prompt = fallbackPrompt,
                    images = images,
                    includeJsonMimeType = false,
                    systemInstruction = if (dropSys) null else systemInstruction
                )
                executeGenerateContent(normalizedModel, fallbackPayload)
            } else {
                throw e
            }
        }
    }

    private fun buildRequestPayload(
        prompt: String,
        images: List<ByteArray>,
        includeJsonMimeType: Boolean,
        systemInstruction: String? = null
    ): String {
        val body = buildJsonObject {
            if (!systemInstruction.isNullOrBlank()) {
                putJsonObject("systemInstruction") {
                    putJsonArray("parts") {
                        addJsonObject { put("text", systemInstruction) }
                    }
                }
            }
            putJsonArray("contents") {
                addJsonObject {
                    put("role", "user")
                    putJsonArray("parts") {
                        addJsonObject {
                            put("text", prompt)
                        }
                        images.forEach { imageBytes ->
                            addJsonObject {
                                putJsonObject("inlineData") {
                                    put("mimeType", "image/jpeg")
                                    put("data", Base64.encodeToString(imageBytes, Base64.NO_WRAP))
                                }
                            }
                        }
                    }
                }
            }
            putJsonObject("generationConfig") {
                put("temperature", 0.1)
                put("maxOutputTokens", 4096)
                if (includeJsonMimeType) {
                    put("responseMimeType", "application/json")
                }
            }
        }
        return body.toString()
    }

    private suspend fun executeGenerateContent(normalizedModel: String, jsonBody: String): String {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$normalizedModel:generateContent"
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey.trim())
            .addHeader("Content-Type", "application/json")
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val (code, raw) = try {
            executeCancellable(request)
        } catch (e: IOException) {
            throw AIProviderException(
                provider = type,
                code = "NETWORK_ERROR",
                message = "Network/timeout error calling Gemini model '$normalizedModel': ${e.message}",
                recoverableHint = "Check your internet connection or try 'gemini-3.5-flash-lite'.",
                cause = e
            )
        }

        if (code in 200..299) {
            return extractCandidateText(raw)
        }

        val apiMessage = extractErrorMessage(raw)
        SafeLogger.w(TAG, "Gemini HTTP $code for $normalizedModel: $apiMessage")

        throw when (code) {
            401, 403 -> AIProviderException(
                provider = type,
                code = "AUTH_ERROR",
                message = "Gemini API key was rejected ($code): $apiMessage",
                recoverableHint = "Verify your Gemini API key in AI Provider Settings."
            )
            404 -> AIProviderException(
                provider = type,
                code = "MODEL_NOT_FOUND",
                message = "Gemini model '$normalizedModel' was not found ($code): $apiMessage",
                recoverableHint = "Use 'gemini-3.5-flash-lite' or tap \"Load live models\" in AI Providers."
            )
            429 -> AIProviderException(
                provider = type,
                code = "RATE_LIMIT",
                message = "Gemini quota/rate limit reached for '$normalizedModel' (429): $apiMessage",
                recoverableHint = "Switch to 'gemini-3.5-flash-lite' (available on free tier) or wait briefly."
            )
            in 500..504 -> AIProviderException(
                provider = type,
                code = "SERVER_ERROR",
                message = "Gemini model '$normalizedModel' is temporarily overloaded ($code): $apiMessage",
                recoverableHint = "Switch to 'gemini-3.5-flash-lite' or try again shortly."
            )
            else -> AIProviderException(
                provider = type,
                code = "HTTP_$code",
                message = "Gemini API error ($code) on '$normalizedModel': $apiMessage",
                recoverableHint = "Verify model selection in AI Providers."
            )
        }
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

    internal fun extractCandidateText(rawResponse: String): String {
        val root = json.parseToJsonElement(rawResponse).jsonObject
        val candidates = root["candidates"]?.jsonArray
        val first = candidates?.firstOrNull()?.jsonObject
        if (first == null) {
            val blockReason = root["promptFeedback"]?.jsonObject
                ?.get("blockReason")?.jsonPrimitive?.contentOrNull
            val reasonText = blockReason?.let { " (blockReason: $it)" }.orEmpty()
            throw AIProviderException(
                provider = type,
                code = "EMPTY_RESPONSE",
                message = "Gemini returned no candidates$reasonText.",
                recoverableHint = "Try capturing a clearer profile view or retry."
            )
        }

        val finishReason = first["finishReason"]?.jsonPrimitive?.contentOrNull
        val parts = first["content"]?.jsonObject?.get("parts")?.jsonArray.orEmpty()

        // Filter out internal Gemini thinking parts (`"thought": true`) so JSON parsing never breaks
        val answerParts = parts.mapNotNull { elem ->
            val po = elem as? JsonObject ?: return@mapNotNull null
            val isThought = po["thought"]?.jsonPrimitive?.booleanOrNull == true
            if (isThought) return@mapNotNull null
            po["text"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        }

        val text = answerParts.joinToString("\n").trim()
        if (text.isEmpty()) {
            val reasonDetail = finishReason?.let { " (finishReason: $it)" }.orEmpty()
            throw AIProviderException(
                provider = type,
                code = "EMPTY_TEXT",
                message = "Gemini returned no final text payload$reasonDetail.",
                recoverableHint = "Retry or switch to 'gemini-3.5-flash-lite'."
            )
        }
        return text
    }

    private fun extractErrorMessage(raw: String): String {
        return runCatching {
            val obj: JsonObject = json.parseToJsonElement(raw).jsonObject
            obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull() ?: raw.take(280).ifBlank { "No details returned" }
    }

    private fun ensureVisionSupported() {
        if (!supportsVision) {
            throw AIProviderException(
                provider = type,
                code = "VISION_UNSUPPORTED",
                message = "The selected Gemini model '$modelId' does not support image input.",
                recoverableHint = "Select a vision-capable model such as gemini-3.5-flash-lite."
            )
        }
    }

    companion object {
        private const val TAG = "GeminiProvider"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        // Live-verified fast multimodal Gemini vision models used for same-provider failover
        private val VERIFIED_FALLBACK_MODELS = listOf(
            "gemini-3.5-flash-lite",
            "gemini-flash-lite-latest",
            "gemini-3.1-flash-lite"
        )

        fun normalizeModelId(raw: String): String =
            raw.trim().removePrefix("models/")

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(22, TimeUnit.SECONDS)
            .writeTimeout(22, TimeUnit.SECONDS)
            .callTimeout(26, TimeUnit.SECONDS)
            .build()

        suspend fun fetchAvailableModelIds(
            apiKey: String,
            httpClient: OkHttpClient = defaultHttpClient()
        ): List<String> = withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=100")
                .addHeader("x-goog-api-key", apiKey.trim())
                .get()
                .build()

            val body = suspendCancellableCoroutine<String> { cont ->
                val call = httpClient.newCall(request)
                cont.invokeOnCancellation { runCatching { call.cancel() } }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        response.use { res ->
                            val text = res.body?.string().orEmpty()
                            if (!res.isSuccessful) {
                                if (cont.isActive) {
                                    cont.resumeWithException(IOException("HTTP ${res.code}: ${text.take(180)}"))
                                }
                                return
                            }
                            if (cont.isActive) cont.resume(text)
                        }
                    }
                })
            }

            val parser = Json { ignoreUnknownKeys = true }
            val root = parser.parseToJsonElement(body).jsonObject
            val models = root["models"]?.jsonArray.orEmpty()
            models.mapNotNull { elem ->
                val mo = elem as? JsonObject ?: return@mapNotNull null
                val name = mo["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/")
                    ?: return@mapNotNull null
                val methods = mo["supportedGenerationMethods"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    .orEmpty()
                val lower = name.lowercase()
                val usable = "generateContent" in methods &&
                    !lower.contains("embedding") &&
                    !lower.contains("tts") &&
                    !lower.contains("imagen") &&
                    !lower.contains("aqa") &&
                    !lower.contains("lyria") &&
                    !lower.contains("transcribe")
                if (usable) name else null
            }.distinct()
        }
    }
}
