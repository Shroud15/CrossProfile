package com.shroud.crossprofile.core.model

import kotlinx.serialization.Serializable

/**
 * Supported social media platforms for bidirectional identification.
 */
@Serializable
enum class SocialPlatform(
    val displayName: String,
    val shortName: String,
    val packageNames: List<String>,
    val hostnames: Set<String>
) {
    FACEBOOK(
        displayName = "Facebook",
        shortName = "FB",
        packageNames = listOf("com.facebook.katana", "com.facebook.lite"),
        hostnames = setOf("www.facebook.com", "facebook.com", "m.facebook.com", "mbasic.facebook.com")
    ),
    INSTAGRAM(
        displayName = "Instagram",
        shortName = "IG",
        packageNames = listOf("com.instagram.android", "com.instagram.lite"),
        hostnames = setOf("www.instagram.com", "instagram.com", "m.instagram.com")
    );

    fun opposite(): SocialPlatform = when (this) {
        FACEBOOK -> INSTAGRAM
        INSTAGRAM -> FACEBOOK
    }

    companion object {
        fun fromPackageName(pkg: String?): SocialPlatform? {
            if (pkg.isNullOrBlank()) return null
            return entries.firstOrNull { pkg in it.packageNames }
        }

        fun fromString(value: String?): SocialPlatform? {
            if (value.isNullOrBlank()) return null
            return when (value.trim().uppercase()) {
                "FACEBOOK", "FB" -> FACEBOOK
                "INSTAGRAM", "IG" -> INSTAGRAM
                else -> null
            }
        }
    }
}

/**
 * Supported embedded web search engines (real website scraping inside WebView — NO search APIs).
 */
@Serializable
enum class SearchEngine(
    val displayName: String,
    val shortName: String,
    val origin: String
) {
    BRAVE(
        displayName = "Brave Search",
        shortName = "Brave",
        origin = "https://search.brave.com"
    ),
    GOOGLE(
        displayName = "Google Search",
        shortName = "Google",
        origin = "https://www.google.com"
    )
}

/**
 * Supported independent AI providers. Both stages of a single run MUST use the same provider.
 */
@Serializable
enum class AIProviderType(
    val displayName: String,
    val shortName: String,
    val defaultModelId: String
) {
    GEMINI(
        displayName = "Google Gemini",
        shortName = "Gemini",
        defaultModelId = "gemini-3.5-flash-lite"
    ),
    DEEPSEEK(
        displayName = "DeepSeek",
        shortName = "DeepSeek",
        defaultModelId = "deepseek-flash"
    )
}

/**
 * Theme preference options.
 */
enum class ThemeMode(val label: String) {
    SYSTEM("Follow system"),
    LIGHT("Light"),
    DARK("Dark")
}

/**
 * Source of an identification trigger.
 */
enum class TriggerSource(val label: String) {
    QUICK_SETTINGS_TILE("Quick Settings Tile"),
    FLOATING_BUBBLE("Floating Bubble"),
    MANUAL_IMAGE_PICK("Selected Screenshot")
}

/**
 * Ordered stages shown in the Processing screen. No fabricated progress percentages.
 */
enum class PipelineStage(val stepIndex: Int, val label: String, val detail: String) {
    IDLE(0, "Ready", "Waiting for profile trigger."),
    CAPTURING_SCREEN(1, "Capturing screen", "Acquiring current profile screenshot via MediaProjection…"),
    DETECTING_PLATFORM(2, "Detecting platform", "Identifying whether Facebook or Instagram is active…"),
    EXTRACTING_NAME(3, "Extracting profile name", "Sending screenshot to the selected AI provider (Call 1 of 2)…"),
    OPENING_BRAVE_SEARCH(4, "Opening search browser", "Launching embedded browser to search…"),
    LOADING_RESULTS(5, "Loading search results", "Waiting for search page and dynamic scripts to finish…"),
    SCRAPING_CONTENT(6, "Scraping rendered content", "Running multi-level HTML, DOM, and visual fallback extraction…"),
    SENDING_TO_AI(7, "Sending scraped results to AI", "Passing collected search results to the same AI provider (Call 2 of 2)…"),
    IDENTIFYING_USERNAME(8, "Identifying destination username", "Matching the official account and filtering fan/impersonation profiles…"),
    VALIDATING_DESTINATION(9, "Validating destination", "Checking username format, URL scheme, hostname, and path safety…"),
    OPENING_PROFILE(10, "Opening profile", "Launching the destination app (or browser fallback)…"),
    COMPLETED(11, "Profile opened", "Corresponding profile identified and launched."),
    AWAITING_USER_CAPTCHA(5, "Verification required", "Search engine requested human verification. Complete it directly in the embedded browser to continue."),
    FAILED(12, "Identification failed", "See diagnostics below for details and recovery options."),
    CANCELLED(13, "Cancelled", "Workflow cancelled and temporary data cleared.");

    fun labelFor(engine: SearchEngine): String = when (this) {
        OPENING_BRAVE_SEARCH -> "Opening ${engine.displayName}"
        else -> label
    }

    fun detailFor(engine: SearchEngine): String {
        val host = engine.origin.removePrefix("https://")
        return when (this) {
            OPENING_BRAVE_SEARCH -> "Launching embedded browser to $host…"
            LOADING_RESULTS -> "Waiting for ${engine.displayName} page and dynamic scripts to finish…"
            SENDING_TO_AI -> "Passing collected ${engine.displayName} results to the same AI provider (Call 2 of 2)…"
            AWAITING_USER_CAPTCHA -> "${engine.displayName} requested human verification. Complete it directly in the embedded browser to continue."
            else -> detail.replace("Brave Search", engine.displayName).replace("search.brave.com", host)
        }
    }
}

/**
 * Outcome saved in Room history.
 */
enum class IdentificationOutcome(val label: String) {
    SUCCESS("Opened"),
    UNCERTAIN("Uncertain"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

/**
 * Result of the first AI call: screenshot -> person's profile name.
 */
data class ProfileExtractionResult(
    val personName: String,
    val sourcePlatform: SocialPlatform,
    val visibleUsername: String? = null,
    val additionalContext: String? = null,
    val confidence: Double,
    val rawResponse: String = "",
    val modelUsed: String = ""
) {
    val isUsable: Boolean
        get() = personName.isNotBlank() && personName.length >= 2 && confidence >= 0.35
}

/**
 * A single person or recognized celebrity returned during Multi-Detection Mode.
 */
data class DetectedPerson(
    val personName: String,
    val visibleUsername: String? = null,
    val sourceHint: String? = null,
    val confidence: Double = 0.0
)

/**
 * Result of Stage 1 in Multi-Detection Mode (all visible text names + recognized celebrities).
 */
data class MultiProfileExtractionResult(
    val sourcePlatform: SocialPlatform,
    val people: List<DetectedPerson>,
    val rawResponse: String = "",
    val modelUsed: String = ""
) {
    val isUsable: Boolean
        get() = people.isNotEmpty()
}

/**
 * A single candidate username/identifier found in Brave Search results for a person & platform.
 */
data class ProfileCandidate(
    val username: String,
    val confidence: Double,
    val reason: String? = null,
    val isHighConfidence: Boolean = false
)

/**
 * A verified match collected during identification, displayed in the squircle results bubble.
 */
data class MultiProfileMatch(
    val personName: String,
    val destinationPlatform: SocialPlatform,
    val username: String,
    val canonicalUrl: String,
    val confidence: Double,
    val reason: String? = null,
    val isTopMatch: Boolean = false
)

/**
 * Result of the second AI call: scraped Brave Search results -> destination username(s).
 */
data class ProfileIdentificationResult(
    val personName: String,
    val sourcePlatform: SocialPlatform,
    val destinationPlatform: SocialPlatform,
    val destinationUsername: String?,
    val confidence: Double,
    val reason: String? = null,
    val isUncertain: Boolean = false,
    val candidates: List<ProfileCandidate> = emptyList(),
    val rawResponse: String = "",
    val modelUsed: String = ""
) {
    val hasCandidate: Boolean
        get() = (!isUncertain && !destinationUsername.isNullOrBlank() && confidence >= 0.50) ||
            candidates.isNotEmpty()
}

/**
 * Extraction fallback hierarchy level actually used during Brave Search scraping.
 */
enum class ExtractionLevel(val level: Int, val label: String) {
    LEVEL_1_RAW_HTML(1, "Raw HTML (Jsoup)"),
    LEVEL_2_RENDERED_DOM(2, "Rendered DOM (JS)"),
    LEVEL_3_RENDERED_TEXT(3, "Rendered Page Text"),
    LEVEL_4_VIEWPORT_SCREENSHOT(4, "Viewport Screenshot"),
    LEVEL_5_MULTI_SCREENSHOT(5, "Multi-Scroll Screenshots"),
    LEVEL_6_BLOCKED_OR_FAILED(6, "Blocked / Incomplete")
}

/**
 * A single structured search result scraped from Brave Search.
 */
@Serializable
data class SearchResultItem(
    val position: Int,
    val title: String,
    val url: String,
    val snippet: String,
    val section: String = "web",
    val isSocialMatch: Boolean = false
)

/**
 * Diagnostic snapshot explaining exactly how Brave Search results were obtained.
 */
data class ExtractionDiagnostics(
    val searchUrl: String,
    val query: String,
    val searchEngine: SearchEngine = SearchEngine.BRAVE,
    val pageTitle: String = "",
    val levelsAttempted: List<ExtractionLevel> = emptyList(),
    val highestLevelSucceeded: ExtractionLevel? = null,
    val rawHtmlResultCount: Int = 0,
    val renderedDomResultCount: Int = 0,
    val scrollIterations: Int = 0,
    val pageHeightPx: Int = 0,
    val visibleTextLength: Int = 0,
    val screenshotsCaptured: Int = 0,
    val isComplete: Boolean = false,
    val incompleteReason: String? = null,
    val captchaDetected: Boolean = false,
    val errorDetail: String? = null
)

/**
 * Complete bundle returned by the embedded Brave Search engine and passed to AI Call 2.
 * Contains the FULL scraped webpage data (no scrolling down).
 */
data class SearchResultCollection(
    val query: String,
    val searchUrl: String,
    val destinationPlatform: SocialPlatform,
    val results: List<SearchResultItem>,
    val renderedPageText: String,
    val structuredMetadata: String = "",
    val outboundLinksSummary: String = "",
    val pageScreenshots: List<ByteArray> = emptyList(),
    val diagnostics: ExtractionDiagnostics,
    val searchEngine: SearchEngine = diagnostics.searchEngine
) {
    val hasUsableData: Boolean
        get() = results.isNotEmpty() ||
            renderedPageText.length >= 120 ||
            outboundLinksSummary.isNotBlank() ||
            pageScreenshots.isNotEmpty()

    /**
     * Formats the full scraped webpage data for the second AI call.
     * Prioritizes target-platform matches & structured results first within a fast 24k-char
     * budget so AI Call 2 responds in ~1.5–3s instead of stalling on bloated HTML/footer noise.
     */
    fun toPromptContext(maxChars: Int = 16_000): String {
        val engineName = searchEngine.displayName
        val sb = StringBuilder()
        sb.appendLine("Search engine: $engineName (full-page scrape without scrolling, $searchUrl)")
        sb.appendLine("Query: $query")
        sb.appendLine("Structured results extracted: ${results.size}")
        if (!diagnostics.isComplete && diagnostics.incompleteReason != null) {
            sb.appendLine("Completeness note: ${diagnostics.incompleteReason}")
        }
        sb.appendLine()

        if (results.isNotEmpty()) {
            // Put exact target-platform (instagram.com / facebook.com) matches right at the top
            val prioritized = results.sortedByDescending { it.isSocialMatch }
            sb.appendLine("=== SCRAPED SEARCH RESULTS (${prioritized.size}) ===")
            prioritized.forEachIndexed { idx, item ->
                if (sb.length >= maxChars - 3_000) return@forEachIndexed
                sb.appendLine("[${idx + 1}] ${item.title}")
                sb.appendLine("    URL: ${item.url}")
                if (item.snippet.isNotBlank()) {
                    sb.appendLine("    Snippet: ${item.snippet.take(360)}")
                }
                if (item.isSocialMatch) {
                    sb.appendLine("    TARGET_PLATFORM_MATCH: YES")
                }
            }
            sb.appendLine()
        }

        if (outboundLinksSummary.isNotBlank() && sb.length < maxChars - 2_000) {
            sb.appendLine("=== OUTBOUND LINKS ===")
            sb.appendLine(outboundLinksSummary.take((maxChars - sb.length - 1_500).coerceAtLeast(1_500)))
            sb.appendLine()
        }

        if (structuredMetadata.isNotBlank() && sb.length < maxChars - 1_500) {
            sb.appendLine("=== METADATA / JSON-LD ===")
            sb.appendLine(structuredMetadata.take((maxChars - sb.length - 1_000).coerceAtLeast(800)))
            sb.appendLine()
        }

        if (renderedPageText.isNotBlank() && sb.length < maxChars - 500) {
            val remaining = (maxChars - sb.length).coerceAtLeast(500)
            sb.appendLine("=== RENDERED WEBPAGE TEXT ===")
            sb.appendLine(renderedPageText.take(remaining))
        }
        return sb.toString().take(maxChars)
    }
}

/**
 * Model descriptor used by Gemini & DeepSeek catalogs.
 */
data class AIModelOption(
    val id: String,
    val displayName: String,
    val description: String,
    val visionSupported: Boolean,
    val isDefault: Boolean = false,
    val badge: String = ""
)

/**
 * Result of testing a provider connection / API key.
 */
data class ProviderTestResult(
    val provider: AIProviderType,
    val modelId: String,
    val success: Boolean,
    val visionVerified: Boolean,
    val message: String,
    val latencyMs: Long = 0L
)

/**
 * Floating bubble appearance & behavior settings.
 */
data class BubbleSettings(
    val enabled: Boolean = false,
    val sizeDp: Float = 58f,
    val opacity: Float = 0.90f,
    val posX: Int = 24,
    val posY: Int = 420
)

/**
 * Live pipeline state emitted via StateFlow to UI, Tile, and notifications.
 */
data class PipelineUiState(
    val isRunning: Boolean = false,
    val stage: PipelineStage = PipelineStage.IDLE,
    val completedStages: Set<PipelineStage> = emptySet(),
    val triggerSource: TriggerSource? = null,
    val activeProvider: AIProviderType? = null,
    val activeModelId: String? = null,
    val sourcePlatform: SocialPlatform? = null,
    val destinationPlatform: SocialPlatform? = null,
    val extractedName: String? = null,
    val extractedSourceUsername: String? = null,
    val extractionConfidence: Double? = null,
    val searchQuery: String? = null,
    val searchUrl: String? = null,
    val searchEngine: SearchEngine = SearchEngine.BRAVE,
    val extractionDiagnostics: ExtractionDiagnostics? = null,
    val scrapedResultsCount: Int = 0,
    val identifiedUsername: String? = null,
    val identificationConfidence: Double? = null,
    val identificationReason: String? = null,
    val destinationUrl: String? = null,
    val launchedNativeApp: Boolean? = null,
    val errorTitle: String? = null,
    val errorMessage: String? = null,
    val errorRecoverableHint: String? = null,
    val pendingScreenshotBytes: ByteArray? = null,
    val multiMatches: List<MultiProfileMatch> = emptyList(),
    val multiProgressLabel: String? = null,
    val startedAtMs: Long = 0L,
    val finishedAtMs: Long = 0L
) {
    val canOpenDestination: Boolean
        get() = !destinationUrl.isNullOrBlank() && identifiedUsername != null
}

/**
 * Structured error thrown by AI providers so UI can present exact recovery hints.
 */
class AIProviderException(
    val provider: AIProviderType,
    val code: String,
    override val message: String,
    val recoverableHint: String? = null,
    cause: Throwable? = null
) : Exception(message, cause)

/**
 * Structured error thrown by the Brave Search embedded browser engine.
 */
class BraveSearchException(
    override val message: String,
    val diagnostics: ExtractionDiagnostics? = null,
    val isCaptchaChallenge: Boolean = false,
    val recoverableHint: String? = null,
    cause: Throwable? = null
) : Exception(message, cause)
