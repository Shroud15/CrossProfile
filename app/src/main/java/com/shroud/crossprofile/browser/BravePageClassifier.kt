package com.shroud.crossprofile.browser

import com.shroud.crossprofile.core.model.SearchEngine
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.util.UsernameValidator
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Shared bot/CAPTCHA/consent vs real search results classification rules for BOTH
 * Brave Search and Google Search.
 *
 * Ensures CrossProfile NEVER scrapes a bot-detection page, slider challenge, Google `/sorry/`
 * page, cookie consent wall, interstitial, or loading screen and NEVER sends non-results data
 * to AI Call 2.
 *
 * Note: CrossProfile NEVER attempts to solve or bypass bot verification — it only detects
 * the state so the user can complete verification/consent directly in the embedded WebView.
 */
object BravePageClassifier {

    private val CAPTCHA_URL_MARKERS = listOf(
        "/captcha",
        "/challenge",
        "/verify",
        "/bot-check",
        "/botcheck",
        "/security-check",
        "/pow",
        "captcha_id=",
        "sliderchallenge",
        "/sorry/",
        "/sorry?",
        "consent.google.",
        "/httpservice/retry/enablejs"
    )

    private val CAPTCHA_TEXT_MARKERS = listOf(
        "verify you are human",
        "human verification",
        "slide to verify",
        "slider challenge",
        "drag the slider",
        "fit the puzzle",
        "complete the security check",
        "security check",
        "checking your browser",
        "please wait while we verify",
        "unusual traffic",
        "our systems have detected unusual traffic",
        "automated requests",
        "are you a robot",
        "bot protection",
        "bot detection",
        "proof of work",
        "just a moment",
        "attention required",
        "one more step",
        "access denied",
        "request blocked",
        "confirm you are human",
        "verify that you're human",
        "verify you're not a robot",
        "robot check",
        "before you continue to google",
        "having trouble accessing google search"
    )

    private val BRAVE_OWN_HOSTS = setOf(
        "search.brave.com",
        "brave.com",
        "www.brave.com",
        "support.brave.com",
        "community.brave.com",
        "imgs.search.brave.com",
        "cdn.search.brave.com",
        "static.brave.com",
        "brave.software",
        "bravesoftware.com"
    )

    private val GOOGLE_OWN_HOSTS = setOf(
        "google.com",
        "www.google.com",
        "m.google.com",
        "accounts.google.com",
        "consent.google.com",
        "support.google.com",
        "policies.google.com",
        "maps.google.com",
        "translate.google.com",
        "news.google.com",
        "play.google.com",
        "myactivity.google.com",
        "gstatic.com",
        "www.gstatic.com",
        "encrypted-tbn0.gstatic.com",
        "googleapis.com",
        "googleusercontent.com",
        "schema.org"
    )

    private val GENERIC_PLATFORM_WORDS = setOf(
        "photos", "videos", "reels", "reel", "posts", "post", "home", "login",
        "signup", "pages", "page", "groups", "group", "official", "profile",
        "facebook", "instagram", "explore", "stories", "story", "watch", "share",
        "embed", "about", "help", "support", "people", "events", "marketplace"
    )

    private val PAREN_OR_AT_HANDLE_REGEX = Regex("@([A-Za-z0-9._]{2,50})")
    private val IG_HEADER_REGEX = Regex(
        "instagram\\s*[·•\\-–|:›>]\\s*([A-Za-z0-9._]{2,30})(.*)$",
        RegexOption.IGNORE_CASE
    )
    private val FB_HEADER_REGEX = Regex(
        "facebook\\s*[·•\\-–|:›>]\\s*([A-Za-z0-9.]{3,50})(.*)$",
        RegexOption.IGNORE_CASE
    )
    private val IG_BREADCRUMB_REGEX = Regex(
        "instagram\\.com\\s*[›>»/]\\s*([A-Za-z0-9._]{2,30})",
        RegexOption.IGNORE_CASE
    )
    private val FB_BREADCRUMB_REGEX = Regex(
        "facebook\\.com\\s*[›>»/]\\s*([A-Za-z0-9.]{3,50})",
        RegexOption.IGNORE_CASE
    )

    /**
     * Infers which search engine owns [url].
     */
    fun detectSearchEngine(url: String): SearchEngine {
        val lower = url.trim().lowercase()
        return if (lower.contains("://www.google.") ||
            lower.contains("://google.") ||
            lower.contains("://m.google.") ||
            lower.contains("consent.google.") ||
            lower.startsWith("/goto?url=")
        ) {
            SearchEngine.GOOGLE
        } else {
            SearchEngine.BRAVE
        }
    }

    /**
     * True when [url] is a modern Google encrypted organic click-redirect (`/goto?url=CAES...`).
     */
    fun isGoogleOrganicGotoUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        if (lower.isEmpty()) return false
        return lower.startsWith("/goto?url=") ||
            (lower.contains("google.") && lower.contains("/goto?url="))
    }

    /**
     * True when Google Search is still showing its ~94 KB SearchGuard JavaScript bootstrap stub
     * (`<title>Google Search</title>` and near-empty visible body text) before auto-loading the
     * real results page. Must be treated as `StillLoading`, NEVER as a CAPTCHA.
     */
    fun isGoogleSearchGuardStub(
        url: String,
        pageTitle: String,
        visibleText: String,
        genuineResultCount: Int
    ): Boolean {
        if (detectSearchEngine(url) != SearchEngine.GOOGLE) return false
        if (isCaptchaUrl(url)) return false
        if (genuineResultCount > 0) return false
        val trimmedTitle = pageTitle.trim()
        return trimmedTitle.equals("Google Search", ignoreCase = true) ||
            visibleText.trim().length < 220
    }

    /**
     * Recovers a canonical Instagram/Facebook profile URL from modern Google Search card text
     * when Google wraps the outbound `href` inside an encrypted `/goto?url=CAES...` token.
     *
     * Rejects generic words, reserved paths, and multi-word display names (e.g.
     * `"Facebook · Iswarya Menon"` without an `@handle`).
     */
    fun synthesizeSocialUrlFromCardText(
        title: String,
        sourceHeader: String,
        snippet: String,
        destinationPlatform: SocialPlatform
    ): String? {
        val normTitle = title.replace('\u00A0', ' ').trim()
        val normHeader = sourceHeader.replace('\u00A0', ' ').trim()
        val normSnippet = snippet.replace('\u00A0', ' ').trim()
        val combinedLower = "$normHeader $normTitle $normSnippet".lowercase()
        val platformKeyword = destinationPlatform.displayName.lowercase()
        if (!combinedLower.contains(platformKeyword)) return null

        fun validateCandidate(raw: String): String? {
            val cleaned = raw.trim().trimEnd('.', ',', ';', ':', ')', ']', '>')
            if (cleaned.lowercase() in GENERIC_PLATFORM_WORDS) return null
            return UsernameValidator.validateAndBuild(cleaned, destinationPlatform)?.canonicalUrl
        }

        // Pattern 1: Explicit @handle in title, then sourceHeader, then snippet
        for (source in listOf(normTitle, normHeader, normSnippet)) {
            for (match in PAREN_OR_AT_HANDLE_REGEX.findAll(source)) {
                val validated = validateCandidate(match.groupValues[1])
                if (validated != null) return validated
            }
        }

        // Pattern 2: "Instagram · <singleTokenHandle>" or "Facebook · <singleTokenHandle>"
        // Reject multi-word display names like "Facebook · Iswarya Menon"
        val headerRegex = if (destinationPlatform == SocialPlatform.INSTAGRAM) IG_HEADER_REGEX else FB_HEADER_REGEX
        for (source in listOf(normHeader, normTitle)) {
            val match = headerRegex.find(source) ?: continue
            val token = match.groupValues[1].trim()
            val trailing = match.groupValues[2].trim()
            val isMultiWordName = trailing.isNotEmpty() &&
                trailing.first().isLetter() &&
                !trailing.startsWith("embed", ignoreCase = true)
            if (isMultiWordName) continue
            // Also check single-token split when header is strictly "Platform · remainder"
            val afterDot = source.substringAfter('·', "")
                .ifBlank { source.substringAfter('•', "") }
                .trim()
            if (afterDot.isNotEmpty() && afterDot.contains(' ') &&
                !afterDot.startsWith("$token ", ignoreCase = false)
            ) {
                continue
            }
            if (afterDot.isNotEmpty() && afterDot.contains(' ')) {
                val nextWord = afterDot.substringAfter(' ').trim()
                if (nextWord.isNotEmpty() && nextWord.first().isLetterOrDigit() &&
                    nextWord.lowercase() !in setOf("embed", "photos", "videos", "reels", "posts", "official")
                ) {
                    continue
                }
            }
            val validated = validateCandidate(token)
            if (validated != null) return validated
        }

        // Pattern 3: Breadcrumb "instagram.com › <handle>" / "facebook.com › <handle>"
        val crumbRegex = if (destinationPlatform == SocialPlatform.INSTAGRAM) IG_BREADCRUMB_REGEX else FB_BREADCRUMB_REGEX
        for (source in listOf(normHeader, normTitle, normSnippet)) {
            val match = crumbRegex.find(source) ?: continue
            val validated = validateCandidate(match.groupValues[1])
            if (validated != null) return validated
        }

        return null
    }

    /**
     * True if the URL itself points to a bot-detection / CAPTCHA / Google `/sorry/` / consent route.
     */
    fun isCaptchaUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        if (lower.isEmpty()) return false
        return CAPTCHA_URL_MARKERS.any { lower.contains(it) }
    }

    /**
     * True if the URL is an actual Brave Search or Google Search results route.
     */
    fun isSearchResultsUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        if (lower.isEmpty() || isCaptchaUrl(lower)) return false
        val isBrave = lower.contains("search.brave.com/search") &&
            (lower.contains("?q=") || lower.contains("&q="))
        val isGoogle = (lower.contains("google.") && lower.contains("/search")) &&
            (lower.contains("?q=") || lower.contains("&q="))
        return isBrave || isGoogle
    }

    /**
     * Unwraps Google redirect URLs like `/url?q=https%3A%2F%2Fwww.instagram.com%2Ffoo%2F&sa=U`
     * or `https://www.google.com/url?url=...` into the actual destination URL.
     */
    fun unwrapGoogleRedirectUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return trimmed
        val normalized = if (trimmed.startsWith("/url?")) "https://www.google.com$trimmed" else trimmed
        val lower = normalized.lowercase()
        if (!lower.contains("google.") || !lower.contains("/url?")) return trimmed
        return runCatching {
            val uri = URI(normalized)
            val query = uri.rawQuery ?: return@runCatching trimmed
            for (part in query.split('&')) {
                val eq = part.indexOf('=')
                if (eq <= 0) continue
                val key = part.substring(0, eq).lowercase()
                if (key == "q" || key == "url" || key == "adurl") {
                    val value = URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8.name())
                    if (value.startsWith("http://", ignoreCase = true) ||
                        value.startsWith("https://", ignoreCase = true)
                    ) {
                        return@runCatching value
                    }
                }
            }
            trimmed
        }.getOrDefault(trimmed)
    }

    /**
     * True if title, URL, or page text indicates a bot-detection / CAPTCHA / consent screen.
     */
    fun detectCaptchaReason(url: String, pageTitle: String, textExcerpt: String): String? {
        if (isCaptchaUrl(url)) return "Search engine URL is a verification/consent page"
        val lowerTitle = pageTitle.trim().lowercase()
        if (lowerTitle.contains("captcha") ||
            lowerTitle.contains("just a moment") ||
            (lowerTitle.contains("verify") && lowerTitle.contains("human")) ||
            lowerTitle.contains("security check") ||
            lowerTitle.contains("attention required") ||
            lowerTitle.contains("before you continue")
        ) {
            return "Verification/consent page title detected: \"$pageTitle\""
        }

        val lowerText = textExcerpt.take(3_500).lowercase()
        val matched = CAPTCHA_TEXT_MARKERS.firstOrNull { lowerText.contains(it) }
        if (matched != null) {
            return "Verification/consent prompt detected (\"$matched\")"
        }
        return null
    }

    /**
     * True if a host belongs to Brave itself (nav/footer/privacy links are NOT search results).
     */
    fun isBraveOwnHost(host: String): Boolean {
        val h = host.trim().lowercase()
        return h in BRAVE_OWN_HOSTS ||
            h.endsWith(".brave.com") ||
            h.endsWith(".brave.software") ||
            h.endsWith(".bravesoftware.com")
    }

    /**
     * True if a host belongs to Google's own internal infrastructure (NOT an external result).
     */
    fun isGoogleOwnHost(host: String): Boolean {
        val h = host.trim().lowercase()
        if (h in GOOGLE_OWN_HOSTS) return true
        return h.endsWith(".gstatic.com") ||
            h.endsWith(".googleapis.com") ||
            h.endsWith(".googleusercontent.com") ||
            h.contains(".google.") ||
            h.startsWith("google.") ||
            h.matches(Regex("^www\\.google\\.[a-z.]+$")) ||
            h.matches(Regex("^m\\.google\\.[a-z.]+$"))
    }

    fun isSearchEngineOwnHost(host: String): Boolean =
        isBraveOwnHost(host) || isGoogleOwnHost(host)

    /**
     * Final strict gate before scraping & sending anything to AI Call 2:
     * MUST be a real search results URL, with NO captcha/consent signal,
     * AND at least one genuine external search result card/link loaded.
     */
    fun isReadyToScrapeResults(
        url: String,
        captchaDetected: Boolean,
        genuineResultCount: Int,
        hasResultsContainer: Boolean,
        visibleTextLength: Int
    ): Boolean {
        if (captchaDetected) return false
        if (!isSearchResultsUrl(url)) return false
        if (genuineResultCount >= 1) return true
        return hasResultsContainer && visibleTextLength >= 300
    }
}
