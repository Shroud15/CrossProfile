package com.shroud.crossprofile.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Supported social media & public profile platforms for worldwide discovery.
 *
 * `FACEBOOK` and `INSTAGRAM` remain the core bidirectional swap platforms (detected automatically
 * via [fromPackageName]). All other platforms are discovered automatically via Wikidata,
 * native username pivots / link-in-bio crawlers, and (strictly as a fallback) global web search.
 */
@Serializable
enum class SocialPlatform(
    val displayName: String,
    val shortName: String,
    val packageNames: List<String>,
    val hostnames: Set<String>,
    val accentHexDark: String = "#9D8CFF",
    val accentHexLight: String = "#5235CC",
    val topBgHexDark: String = "#332963",
    val topBgHexLight: String = "#E8E2FF",
    val sortOrder: Int = 99
) {
    FACEBOOK(
        displayName = "Facebook",
        shortName = "FB",
        packageNames = listOf("com.facebook.katana", "com.facebook.lite"),
        hostnames = setOf("www.facebook.com", "facebook.com", "m.facebook.com", "mbasic.facebook.com", "fb.com"),
        accentHexDark = "#7C5CFA",
        accentHexLight = "#5235CC",
        topBgHexDark = "#3B2D6E",
        topBgHexLight = "#E5DEFF",
        sortOrder = 2
    ),
    INSTAGRAM(
        displayName = "Instagram",
        shortName = "IG",
        packageNames = listOf("com.instagram.android", "com.instagram.lite"),
        hostnames = setOf("www.instagram.com", "instagram.com", "m.instagram.com"),
        accentHexDark = "#EC407A",
        accentHexLight = "#C2185B",
        topBgHexDark = "#5B1A35",
        topBgHexLight = "#FFD8E7",
        sortOrder = 1
    ),
    YOUTUBE(
        displayName = "YouTube",
        shortName = "YT",
        packageNames = listOf("com.google.android.youtube"),
        hostnames = setOf("www.youtube.com", "youtube.com", "m.youtube.com"),
        accentHexDark = "#FF5252",
        accentHexLight = "#C62828",
        topBgHexDark = "#591A1A",
        topBgHexLight = "#FFE0E0",
        sortOrder = 3
    ),
    TIKTOK(
        displayName = "TikTok",
        shortName = "TT",
        packageNames = listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        hostnames = setOf("www.tiktok.com", "tiktok.com", "m.tiktok.com"),
        accentHexDark = "#26C6DA",
        accentHexLight = "#00838F",
        topBgHexDark = "#124249",
        topBgHexLight = "#D7F6FA",
        sortOrder = 4
    ),
    X(
        displayName = "X",
        shortName = "X",
        packageNames = listOf("com.twitter.android"),
        hostnames = setOf("x.com", "www.x.com", "mobile.x.com", "twitter.com", "www.twitter.com", "mobile.twitter.com"),
        accentHexDark = "#B0BEC5",
        accentHexLight = "#263238",
        topBgHexDark = "#2E353B",
        topBgHexLight = "#E6EAEE",
        sortOrder = 5
    ),
    THREADS(
        displayName = "Threads",
        shortName = "TH",
        packageNames = listOf("com.instagram.barcelona"),
        hostnames = setOf("www.threads.net", "threads.net", "www.threads.com", "threads.com"),
        accentHexDark = "#D1C4E9",
        accentHexLight = "#311B92",
        topBgHexDark = "#332B45",
        topBgHexLight = "#EDE7F6",
        sortOrder = 6
    ),
    SNAPCHAT(
        displayName = "Snapchat",
        shortName = "SC",
        packageNames = listOf("com.snapchat.android"),
        hostnames = setOf("www.snapchat.com", "snapchat.com"),
        accentHexDark = "#FFCA28",
        accentHexLight = "#B28704",
        topBgHexDark = "#4B3F12",
        topBgHexLight = "#FFF6CC",
        sortOrder = 7
    ),
    LINKEDIN(
        displayName = "LinkedIn",
        shortName = "IN",
        packageNames = listOf("com.linkedin.android"),
        hostnames = setOf("www.linkedin.com", "linkedin.com", "m.linkedin.com"),
        accentHexDark = "#42A5F5",
        accentHexLight = "#0A66C2",
        topBgHexDark = "#123456",
        topBgHexLight = "#DCEEFF",
        sortOrder = 8
    ),
    TWITCH(
        displayName = "Twitch",
        shortName = "TW",
        packageNames = listOf("tv.twitch.android.app"),
        hostnames = setOf("www.twitch.tv", "twitch.tv", "m.twitch.tv"),
        accentHexDark = "#AB47BC",
        accentHexLight = "#6A1B9A",
        topBgHexDark = "#3E1B4B",
        topBgHexLight = "#F3DCF9",
        sortOrder = 9
    ),
    REDDIT(
        displayName = "Reddit",
        shortName = "RD",
        packageNames = listOf("com.reddit.frontpage"),
        hostnames = setOf("www.reddit.com", "reddit.com", "old.reddit.com", "m.reddit.com"),
        accentHexDark = "#FF7043",
        accentHexLight = "#D84315",
        topBgHexDark = "#4E2216",
        topBgHexLight = "#FFE3D9",
        sortOrder = 10
    ),
    TELEGRAM(
        displayName = "Telegram",
        shortName = "TG",
        packageNames = listOf("org.telegram.messenger", "org.telegram.plus"),
        hostnames = setOf("t.me", "www.t.me", "telegram.me"),
        accentHexDark = "#29B6F6",
        accentHexLight = "#0277BD",
        topBgHexDark = "#113A4D",
        topBgHexLight = "#D6F1FE",
        sortOrder = 11
    ),
    BLUESKY(
        displayName = "Bluesky",
        shortName = "BS",
        packageNames = listOf("xyz.blueskyweb.app"),
        hostnames = setOf("bsky.app", "www.bsky.app"),
        accentHexDark = "#4FC3F7",
        accentHexLight = "#0288D1",
        topBgHexDark = "#133B50",
        topBgHexLight = "#DCF3FF",
        sortOrder = 12
    ),
    GITHUB(
        displayName = "GitHub",
        shortName = "GH",
        packageNames = listOf("com.github.android"),
        hostnames = setOf("github.com", "www.github.com"),
        accentHexDark = "#90CAF9",
        accentHexLight = "#24292F",
        topBgHexDark = "#242E3D",
        topBgHexLight = "#E6EBF0",
        sortOrder = 13
    ),
    PINTEREST(
        displayName = "Pinterest",
        shortName = "PN",
        packageNames = listOf("com.pinterest"),
        hostnames = setOf("www.pinterest.com", "pinterest.com", "pin.it"),
        accentHexDark = "#EF5350",
        accentHexLight = "#BD081C",
        topBgHexDark = "#4F191C",
        topBgHexLight = "#FFDDE0",
        sortOrder = 14
    ),
    SPOTIFY(
        displayName = "Spotify",
        shortName = "SP",
        packageNames = listOf("com.spotify.music"),
        hostnames = setOf("open.spotify.com"),
        accentHexDark = "#66BB6A",
        accentHexLight = "#1B5E20",
        topBgHexDark = "#173D1E",
        topBgHexLight = "#DCF6DE",
        sortOrder = 15
    ),
    IMDB(
        displayName = "IMDb",
        shortName = "IM",
        packageNames = listOf("com.imdb.mobile"),
        hostnames = setOf("www.imdb.com", "imdb.com", "m.imdb.com"),
        accentHexDark = "#FBC02D",
        accentHexLight = "#8D6E00",
        topBgHexDark = "#473912",
        topBgHexLight = "#FFF3C4",
        sortOrder = 16
    ),
    WIKIPEDIA(
        displayName = "Wikipedia",
        shortName = "WK",
        packageNames = listOf("org.wikipedia"),
        hostnames = setOf("en.wikipedia.org", "wikipedia.org", "www.wikipedia.org"),
        accentHexDark = "#CFD8DC",
        accentHexLight = "#37474F",
        topBgHexDark = "#2C3539",
        topBgHexLight = "#E8EEF0",
        sortOrder = 17
    ),
    WEBSITE(
        displayName = "Official Website",
        shortName = "WEB",
        packageNames = emptyList(),
        hostnames = emptySet(),
        accentHexDark = "#7FD5D4",
        accentHexLight = "#00695C",
        topBgHexDark = "#0E3C3C",
        topBgHexLight = "#D6F3F2",
        sortOrder = 18
    ),
    OTHER(
        displayName = "Other Profile",
        shortName = "LINK",
        packageNames = emptyList(),
        hostnames = emptySet(),
        accentHexDark = "#C9BEFF",
        accentHexLight = "#4A3A9A",
        topBgHexDark = "#2E2748",
        topBgHexLight = "#ECE8FF",
        sortOrder = 19
    );

    val isCoreSwapPlatform: Boolean
        get() = this == FACEBOOK || this == INSTAGRAM

    fun opposite(): SocialPlatform = when (this) {
        FACEBOOK -> INSTAGRAM
        INSTAGRAM -> FACEBOOK
        else -> INSTAGRAM
    }

    companion object {
        /**
         * Strictly detects ONLY the core bidirectional swap apps (Facebook / FB Lite / Instagram / IG Lite).
         * Every other app (YouTube, TikTok, X, Chrome, gallery, etc.) intentionally returns `null`
         * so it triggers the universal any-screen multi-platform discovery workflow.
         */
        fun fromPackageName(pkg: String?): SocialPlatform? {
            if (pkg.isNullOrBlank()) return null
            return when {
                pkg in FACEBOOK.packageNames -> FACEBOOK
                pkg in INSTAGRAM.packageNames -> INSTAGRAM
                else -> null
            }
        }

        fun fromString(value: String?): SocialPlatform? {
            if (value.isNullOrBlank()) return null
            val raw = value.trim()
            if (raw.startsWith("OTHER:", ignoreCase = true)) return OTHER
            return when (raw.uppercase()) {
                "FACEBOOK", "FB" -> FACEBOOK
                "INSTAGRAM", "IG", "INSTA" -> INSTAGRAM
                "YOUTUBE", "YT" -> YOUTUBE
                "TIKTOK", "TT" -> TIKTOK
                "X", "TWITTER", "X/TWITTER", "TWITTER/X" -> X
                "THREADS", "TH" -> THREADS
                "SNAPCHAT", "SC", "SNAP" -> SNAPCHAT
                "LINKEDIN", "IN" -> LINKEDIN
                "TWITCH", "TW" -> TWITCH
                "REDDIT", "RD" -> REDDIT
                "TELEGRAM", "TG" -> TELEGRAM
                "BLUESKY", "BS", "BSKY" -> BLUESKY
                "GITHUB", "GH" -> GITHUB
                "PINTEREST", "PN", "PIN" -> PINTEREST
                "SPOTIFY", "SP" -> SPOTIFY
                "IMDB", "IM" -> IMDB
                "WIKIPEDIA", "WIKI", "WK" -> WIKIPEDIA
                "WEBSITE", "WEB", "OFFICIAL_WEBSITE", "OFFICIAL WEBSITE", "SITE" -> WEBSITE
                "OTHER", "LINK", "LINKTREE" -> OTHER
                else -> null
            }
        }

        /**
         * Parses a Room storage key (e.g. `"INSTAGRAM"` or `"OTHER:SoundCloud"`) into its
         * typed [SocialPlatform] and optional custom platform label.
         */
        fun parseStorageKey(raw: String?): Pair<SocialPlatform, String?> {
            if (raw.isNullOrBlank()) return OTHER to null
            val trimmed = raw.trim()
            if (trimmed.startsWith("OTHER:", ignoreCase = true)) {
                val custom = trimmed.substringAfter(':').trim().takeIf { it.isNotBlank() }
                return OTHER to custom
            }
            val parsed = fromString(trimmed)
            return if (parsed != null) {
                parsed to null
            } else {
                OTHER to trimmed
            }
        }
    }
}

/**
 * Supported embedded web search engines (real website scraping inside WebView — NO search APIs).
 * Used strictly as a fallback when Wikidata and native username/link-in-bio pivots yield
 * insufficient results.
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
 * Supported independent AI providers. Both AI stages of a single run MUST use the same provider.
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
    CAPTURING_SCREEN(1, "Capturing screen", "Acquiring current screenshot via MediaProjection or Accessibility…"),
    DETECTING_PLATFORM(2, "Detecting active app", "Checking whether Facebook, Instagram, or another app is active…"),
    EXTRACTING_NAME(3, "Identifying people", "Sending screenshot to the selected AI provider (Call 1)…"),
    QUERYING_WIKIDATA(4, "Wikidata Knowledge Graph", "Tool 1: looking up official verified social handles on Wikidata…"),
    RUNNING_USERNAME_PIVOT(5, "Username Pivot & Link-in-Bio", "Tool 2: pivoting handles across platforms & crawling rel=\"me\" / Linktree…"),
    OPENING_BRAVE_SEARCH(6, "Opening search browser (Fallback)", "Fallback: launching embedded browser to search all social handles…"),
    LOADING_RESULTS(7, "Loading search results (Fallback)", "Fallback: waiting for search page and dynamic scripts to finish…"),
    SCRAPING_CONTENT(8, "Scraping rendered content (Fallback)", "Fallback: running multi-level HTML, DOM, and visual extraction…"),
    SENDING_TO_AI(9, "Sending scraped results to AI (Fallback)", "Fallback: sending scraped search results to the same AI provider (Call 2)…"),
    IDENTIFYING_USERNAME(10, "Matching social profiles", "Ranking verified handles across all platforms…"),
    VALIDATING_DESTINATION(11, "Validating destination", "Checking username format, URL scheme, hostname, and path safety…"),
    OPENING_PROFILE(12, "Opening profile", "Launching the destination app (or results bubble)…"),
    COMPLETED(13, "Profiles ready", "Matching social profiles identified."),
    AWAITING_USER_CAPTCHA(7, "Verification required", "Search engine requested human verification. Complete it directly in the embedded browser to continue."),
    FAILED(14, "Identification failed", "See diagnostics below for details and recovery options."),
    CANCELLED(15, "Cancelled", "Workflow cancelled and temporary data cleared.");

    val isFallbackStage: Boolean
        get() = this == OPENING_BRAVE_SEARCH ||
            this == LOADING_RESULTS ||
            this == SCRAPING_CONTENT ||
            this == SENDING_TO_AI

    fun labelFor(engine: SearchEngine): String = when (this) {
        OPENING_BRAVE_SEARCH -> "Opening ${engine.displayName} (Fallback)"
        else -> label
    }

    fun detailFor(engine: SearchEngine): String {
        val host = engine.origin.removePrefix("https://")
        return when (this) {
            OPENING_BRAVE_SEARCH -> "Fallback: launching embedded browser to $host…"
            LOADING_RESULTS -> "Fallback: waiting for ${engine.displayName} page and dynamic scripts to finish…"
            SENDING_TO_AI -> "Fallback: passing collected ${engine.displayName} results to the same AI provider (Call 2)…"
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
 * A single person or recognized celebrity returned during identification.
 */
data class DetectedPerson(
    val personName: String,
    val visibleUsername: String? = null,
    val sourceHint: String? = null,
    val confidence: Double = 0.0
)

/**
 * Result of Stage 1 in Multi-Detection / Any-Screen Mode.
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
 * A single candidate username/identifier found for a person & platform.
 */
data class ProfileCandidate(
    val username: String,
    val confidence: Double,
    val reason: String? = null,
    val isHighConfidence: Boolean = false
)

/**
 * A global candidate profile extracted from fallback Google/Brave scraping across ANY platform.
 */
data class GlobalProfileCandidate(
    val platform: SocialPlatform,
    val customPlatformName: String? = null,
    val username: String,
    val url: String? = null,
    val confidence: Double,
    val reason: String? = null,
    val isHighConfidence: Boolean = false
)

/**
 * Result of the global second-stage AI call over scraped Google/Brave fallback search data.
 */
data class GlobalProfileIdentificationResult(
    val personName: String,
    val sourcePlatform: SocialPlatform?,
    val candidates: List<GlobalProfileCandidate>,
    val isUncertain: Boolean = false,
    val rawResponse: String = "",
    val modelUsed: String = ""
)

/**
 * A verified match collected during identification, displayed in the squircle results bubble.
 */
@Serializable
data class MultiProfileMatch(
    val personName: String,
    val destinationPlatform: SocialPlatform,
    val username: String,
    val canonicalUrl: String,
    val confidence: Double,
    val reason: String? = null,
    val isTopMatch: Boolean = false,
    val customPlatformName: String? = null,
    val sourceTag: String? = null
) {
    fun platformDisplayLabel(): String =
        customPlatformName?.takeIf { it.isNotBlank() } ?: destinationPlatform.displayName

    fun platformStorageKey(): String =
        if (destinationPlatform == SocialPlatform.OTHER && !customPlatformName.isNullOrBlank()) {
            "OTHER:$customPlatformName"
        } else {
            destinationPlatform.name
        }
}

/**
 * Result of the single-platform second AI call (kept for backward compatibility & unit tests).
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
 * Extraction fallback hierarchy level actually used during search scraping.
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
 * A single structured search result scraped from Brave Search or Google Search.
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
 * Diagnostic snapshot explaining exactly how fallback search results were obtained.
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
 * Complete bundle returned by the embedded fallback search engine and passed to AI Call 2.
 * [destinationPlatform] is `null` in universal all-platforms mode.
 */
data class SearchResultCollection(
    val query: String,
    val searchUrl: String,
    val destinationPlatform: SocialPlatform? = null,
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
     * Prioritizes social-profile matches first within a fast budget so AI Call 2 stays snappy.
     */
    fun toPromptContext(maxChars: Int = 20_000): String {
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
            val prioritized = results.sortedByDescending { it.isSocialMatch }
            sb.appendLine("=== SCRAPED SEARCH RESULTS (${prioritized.size}) ===")
            prioritized.forEachIndexed { idx, item ->
                if (sb.length >= maxChars - 3_500) return@forEachIndexed
                sb.appendLine("[${idx + 1}] ${item.title}")
                sb.appendLine("    URL: ${item.url}")
                if (item.snippet.isNotBlank()) {
                    sb.appendLine("    Snippet: ${item.snippet.take(360)}")
                }
                if (item.isSocialMatch) {
                    sb.appendLine("    SOCIAL_PROFILE_MATCH: YES")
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
    val skippedStages: Set<PipelineStage> = emptySet(),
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
    val resolutionSummary: String? = null,
    val wikidataMatchCount: Int = 0,
    val wikidataStatus: String? = null,
    val pivotMatchCount: Int = 0,
    val pivotStatus: String? = null,
    val personBranches: List<PersonBranchState> = emptyList(),
    val currentBatchIndex: Int = 0,
    val totalBatches: Int = 0,
    val batchSize: Int = 6,
    val startedAtMs: Long = 0L,
    val finishedAtMs: Long = 0L
) {
    val canOpenDestination: Boolean
        get() = !destinationUrl.isNullOrBlank() && identifiedUsername != null
}

/**
 * Live per-person status along CrossProfile's branching OSINT-vs-Fallback pipeline.
 */
@Serializable
enum class PersonBranchStatus(val label: String) {
    QUEUED("Queued"),
    OSINT_WIKIDATA("Wikidata"),
    OSINT_PIVOT("Pivot / Bio"),
    OSINT_DONE("OSINT Direct"),
    REROUTING_TO_FALLBACK("OSINT miss → Fallback"),
    FALLBACK_SEARCHING("Web Search"),
    FALLBACK_AI("AI Call 2"),
    FALLBACK_DONE("Fallback Done"),
    FAILED("No Match")
}

/**
 * State snapshot for one detected person's independent branch in the dynamic pipeline diagram.
 */
@Serializable
data class PersonBranchState(
    val id: String,
    val index: Int,
    val batchIndex: Int,
    val personName: String,
    val visibleUsername: String? = null,
    val status: PersonBranchStatus = PersonBranchStatus.QUEUED,
    val wikidataHits: Int = 0,
    val pivotHits: Int = 0,
    val fallbackHits: Int = 0,
    val totalMatches: Int = 0,
    val tookFallbackPath: Boolean = false,
    val detail: String = "Queued…"
) {
    val isTerminal: Boolean
        get() = status == PersonBranchStatus.OSINT_DONE ||
            status == PersonBranchStatus.FALLBACK_DONE ||
            status == PersonBranchStatus.FAILED

    val isOsintActive: Boolean
        get() = status == PersonBranchStatus.OSINT_WIKIDATA ||
            status == PersonBranchStatus.OSINT_PIVOT

    val isFallbackActive: Boolean
        get() = status == PersonBranchStatus.REROUTING_TO_FALLBACK ||
            status == PersonBranchStatus.FALLBACK_SEARCHING ||
            status == PersonBranchStatus.FALLBACK_AI
}

/**
 * Compact persisted snapshot of a completed/failed pipeline run, stored in Room History
 * so tapping a History card opens the exact same live-style Pipeline screen (diagram, OSINT
 * counts, all discovered profiles/usernames, diagnostics, and 12-stage timeline).
 */
@Serializable
data class PipelineSnapshot(
    val stage: String = PipelineStage.COMPLETED.name,
    val completedStages: List<String> = emptyList(),
    val skippedStages: List<String> = emptyList(),
    val triggerSource: String? = null,
    val activeProvider: String? = null,
    val activeModelId: String? = null,
    val sourcePlatform: String? = null,
    val destinationPlatform: String? = null,
    val extractedName: String? = null,
    val extractedSourceUsername: String? = null,
    val extractionConfidence: Double? = null,
    val searchQuery: String? = null,
    val searchUrl: String? = null,
    val searchEngine: String = SearchEngine.BRAVE.name,
    val scrapedResultsCount: Int = 0,
    val identifiedUsername: String? = null,
    val identificationConfidence: Double? = null,
    val identificationReason: String? = null,
    val destinationUrl: String? = null,
    val errorTitle: String? = null,
    val errorMessage: String? = null,
    val errorRecoverableHint: String? = null,
    val multiMatches: List<MultiProfileMatch> = emptyList(),
    val resolutionSummary: String? = null,
    val wikidataMatchCount: Int = 0,
    val wikidataStatus: String? = null,
    val pivotMatchCount: Int = 0,
    val pivotStatus: String? = null,
    val personBranches: List<PersonBranchState> = emptyList(),
    val currentBatchIndex: Int = 0,
    val totalBatches: Int = 0,
    val batchSize: Int = 6,
    val startedAtMs: Long = 0L,
    val finishedAtMs: Long = 0L
) {
    fun toUiState(): PipelineUiState {
        val parsedStage = runCatching { PipelineStage.valueOf(stage) }.getOrDefault(PipelineStage.COMPLETED)
        val parsedEngine = runCatching { SearchEngine.valueOf(searchEngine) }.getOrDefault(SearchEngine.BRAVE)
        val parsedTrigger = triggerSource?.let { raw -> runCatching { TriggerSource.valueOf(raw) }.getOrNull() }
        val parsedProvider = activeProvider?.let { raw -> runCatching { AIProviderType.valueOf(raw) }.getOrNull() }
        val parsedSrc = sourcePlatform?.let { raw -> SocialPlatform.fromString(raw) }
        val parsedDst = destinationPlatform?.let { raw -> SocialPlatform.fromString(raw) }
        val completed = completedStages.mapNotNull { raw ->
            runCatching { PipelineStage.valueOf(raw) }.getOrNull()
        }.toSet()
        val skipped = skippedStages.mapNotNull { raw ->
            runCatching { PipelineStage.valueOf(raw) }.getOrNull()
        }.toSet()

        return PipelineUiState(
            isRunning = false,
            stage = parsedStage,
            completedStages = completed,
            skippedStages = skipped,
            triggerSource = parsedTrigger,
            activeProvider = parsedProvider,
            activeModelId = activeModelId,
            sourcePlatform = parsedSrc,
            destinationPlatform = parsedDst,
            extractedName = extractedName,
            extractedSourceUsername = extractedSourceUsername,
            extractionConfidence = extractionConfidence,
            searchQuery = searchQuery,
            searchUrl = searchUrl,
            searchEngine = parsedEngine,
            scrapedResultsCount = scrapedResultsCount,
            identifiedUsername = identifiedUsername,
            identificationConfidence = identificationConfidence,
            identificationReason = identificationReason,
            destinationUrl = destinationUrl,
            errorTitle = errorTitle,
            errorMessage = errorMessage,
            errorRecoverableHint = errorRecoverableHint,
            multiMatches = multiMatches,
            resolutionSummary = resolutionSummary,
            wikidataMatchCount = wikidataMatchCount,
            wikidataStatus = wikidataStatus,
            pivotMatchCount = pivotMatchCount,
            pivotStatus = pivotStatus,
            personBranches = personBranches,
            currentBatchIndex = currentBatchIndex,
            totalBatches = totalBatches,
            batchSize = batchSize,
            startedAtMs = startedAtMs,
            finishedAtMs = finishedAtMs
        )
    }

    companion object {
        private val codec = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun fromUiState(state: PipelineUiState): PipelineSnapshot = PipelineSnapshot(
            stage = state.stage.name,
            completedStages = state.completedStages.map { it.name },
            skippedStages = state.skippedStages.map { it.name },
            triggerSource = state.triggerSource?.name,
            activeProvider = state.activeProvider?.name,
            activeModelId = state.activeModelId,
            sourcePlatform = state.sourcePlatform?.name,
            destinationPlatform = state.destinationPlatform?.name,
            extractedName = state.extractedName,
            extractedSourceUsername = state.extractedSourceUsername,
            extractionConfidence = state.extractionConfidence,
            searchQuery = state.searchQuery,
            searchUrl = state.searchUrl,
            searchEngine = state.searchEngine.name,
            scrapedResultsCount = state.scrapedResultsCount,
            identifiedUsername = state.identifiedUsername,
            identificationConfidence = state.identificationConfidence,
            identificationReason = state.identificationReason,
            destinationUrl = state.destinationUrl,
            errorTitle = state.errorTitle,
            errorMessage = state.errorMessage,
            errorRecoverableHint = state.errorRecoverableHint,
            multiMatches = state.multiMatches,
            resolutionSummary = state.resolutionSummary,
            wikidataMatchCount = state.wikidataMatchCount,
            wikidataStatus = state.wikidataStatus,
            pivotMatchCount = state.pivotMatchCount,
            pivotStatus = state.pivotStatus,
            personBranches = state.personBranches,
            currentBatchIndex = state.currentBatchIndex,
            totalBatches = state.totalBatches,
            batchSize = state.batchSize,
            startedAtMs = state.startedAtMs,
            finishedAtMs = state.finishedAtMs
        )

        fun toJson(state: PipelineUiState): String =
            codec.encodeToString(fromUiState(state))

        fun fromJson(raw: String?): PipelineUiState? {
            if (raw.isNullOrBlank()) return null
            return runCatching { codec.decodeFromString<PipelineSnapshot>(raw).toUiState() }.getOrNull()
        }
    }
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
 * Structured error thrown by the embedded search browser engine.
 */
class BraveSearchException(
    override val message: String,
    val diagnostics: ExtractionDiagnostics? = null,
    val isCaptchaChallenge: Boolean = false,
    val recoverableHint: String? = null,
    cause: Throwable? = null
) : Exception(message, cause)
