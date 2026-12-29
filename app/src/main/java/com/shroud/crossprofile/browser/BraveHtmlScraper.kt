package com.shroud.crossprofile.browser

import com.shroud.crossprofile.core.model.SearchEngine
import com.shroud.crossprofile.core.model.SearchResultItem
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.util.UsernameValidator
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URI

/**
 * Full-page HTML scraper supporting BOTH Brave Search and Google Search:
 * - Unwraps Google `/url?q=...` and `/url?url=...` redirects.
 * - Matches both Brave & Google structural containers and semantic `a:has(h3)` anchors.
 * - Decodes JSON-escaped (`\/`, `\u002f`, `\u003d`) and URL-encoded (`%3A%2F%2F`)
 *   Instagram/Facebook profile URLs embedded inside inline `<script>` hydration blobs.
 */
object BraveHtmlScraper {

    data class RawHtmlParseResult(
        val pageTitle: String,
        val results: List<SearchResultItem>,
        val bodyText: String,
        val outboundLinksSummary: String,
        val metadataSummary: String,
        val looksLikeCaptcha: Boolean
    )

    private val BRAVE_RESULT_SELECTORS = listOf(
        "div.snippet[data-type=web]",
        "[data-type=web]",
        "aside .infobox, #infobox, .infobox",
        "[data-type]",
        "div.result",
        "main article",
        "section#results > div"
    )

    private val GOOGLE_RESULT_SELECTORS = listOf(
        "div.MjjYud",
        "div.tF2Cxc",
        "div.g",
        "div.mnr-c",
        "div.Ww4FFb",
        "div.xpd",
        "div.ezO2md",
        "[data-sokoban-container]",
        "#rso > div",
        "#rhs",
        "main article"
    )

    fun parse(
        html: String,
        destinationPlatform: SocialPlatform?,
        searchEngine: SearchEngine = SearchEngine.BRAVE
    ): RawHtmlParseResult {
        if (html.isBlank()) {
            return RawHtmlParseResult("", emptyList(), "", "", "", false)
        }

        val doc = Jsoup.parse(html, "${searchEngine.origin}/")
        val pageTitle = doc.title().orEmpty().trim()
        // Strip script/style/noscript/template before extracting visible text so inline JS strings
        // containing "recaptcha", "/sorry/index", or "enablejs" NEVER trigger false CAPTCHA flags!
        val textDoc = doc.clone()
        textDoc.select("script, style, noscript, template").remove()
        val bodyText = textDoc.body()?.wholeText()?.replace(Regex("[ \\t]+\\n"), "\n")
            ?.replace(Regex("\\n{3,}"), "\n\n")
            ?.trim()
            .orEmpty()
            .ifBlank { textDoc.body()?.text()?.trim().orEmpty() }

        val results = mutableListOf<SearchResultItem>()
        val seenUrls = mutableSetOf<String>()
        val selectors = if (searchEngine == SearchEngine.GOOGLE) {
            GOOGLE_RESULT_SELECTORS + BRAVE_RESULT_SELECTORS
        } else {
            BRAVE_RESULT_SELECTORS
        }

        // Pass 1: Extract ALL structured containers from the entire HTML document
        for (selector in selectors) {
            val elements = doc.select(selector)
            if (elements.isEmpty()) continue
            for (el in elements) {
                val item = extractFromContainer(el, results.size + 1, destinationPlatform, searchEngine) ?: continue
                val key = normalizeUrlKey(item.url)
                if (seenUrls.add(key)) {
                    results.add(item)
                }
            }
        }

        // Pass 1B: Modern Google organic cards & citation pills (handles encrypted /goto?url= links!)
        val outboundLines = mutableListOf<String>()
        val seenOutbound = mutableSetOf<String>()
        if (searchEngine == SearchEngine.GOOGLE) {
            val googleCards = doc.select("#rso > div, div.MjjYud, div.g, div.xpd, div.mnr-c, div.Ww4FFb, [data-hveid], #rhs")
            for (card in googleCards) {
                val sourceHeader = card.selectFirst("[data-snf=dqs64d], .VuuXrf, .GkAmnd, cite, a.PMDqCb[aria-label]")
                    ?.let { it.attr("aria-label").ifBlank { it.text() } }
                    .orEmpty()
                    .replace('\u00A0', ' ')
                    .trim()
                val metaLine = card.selectFirst("[data-snf=X87mVe], .nC62wb")?.text().orEmpty()
                    .replace('\u00A0', ' ')
                    .trim()
                val heading = card.selectFirst("h3, [role=heading], [data-snf=GuLy6c], .MBeuO, h2")?.text().orEmpty()
                    .replace('\u00A0', ' ')
                    .trim()
                val snippetText = card.selectFirst("[data-snf=nke7rc], .VwiC3b, .yXK7lf, [data-sncf], .IsZvec, p")?.text().orEmpty()
                    .replace('\u00A0', ' ')
                    .trim()
                    .ifBlank { card.text().replace(heading, "").trim() }
                    .take(700)
                val combinedSnippet = listOf(sourceHeader, metaLine, snippetText)
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
                    .take(800)

                val synthUrl = if (destinationPlatform != null) {
                    BravePageClassifier.synthesizeSocialUrlFromCardText(
                        title = heading,
                        sourceHeader = sourceHeader,
                        snippet = snippetText,
                        destinationPlatform = destinationPlatform
                    )
                } else {
                    BravePageClassifier.synthesizeAnySocialUrlFromCardText(
                        title = heading,
                        sourceHeader = sourceHeader,
                        snippet = snippetText
                    )
                }
                if (synthUrl != null) {
                    val key = normalizeUrlKey(synthUrl)
                    if (seenOutbound.add(key)) {
                        outboundLines.add("${heading.ifBlank { sourceHeader }.take(120)} -> $synthUrl")
                    }
                    if (seenUrls.add(key)) {
                        results.add(
                            SearchResultItem(
                                position = results.size + 1,
                                title = heading.ifBlank { sourceHeader.ifBlank { synthUrl } }.take(280),
                                url = synthUrl,
                                snippet = combinedSnippet,
                                section = "google_social_card",
                                isSocialMatch = true
                            )
                        )
                    }
                } else if (heading.isNotBlank()) {
                    val gotoAnchor = card.selectFirst("a[href^=/goto?url=], a[href*=/goto?url=]")
                    if (gotoAnchor != null) {
                        val absGoto = gotoAnchor.absUrl("href").ifBlank {
                            val raw = gotoAnchor.attr("href")
                            if (raw.startsWith("/")) "${searchEngine.origin}$raw" else raw
                        }
                        val key = normalizeUrlKey(absGoto.substringBefore('&'))
                        if (key.isNotBlank() && seenUrls.add(key)) {
                            val mentionsTarget = if (destinationPlatform != null) {
                                "$sourceHeader $heading".contains(destinationPlatform.displayName, ignoreCase = true)
                            } else {
                                val lh = "$sourceHeader $heading".lowercase()
                                GLOBAL_SOCIAL_KEYWORDS.any { lh.contains(it) }
                            }
                            results.add(
                                SearchResultItem(
                                    position = results.size + 1,
                                    title = heading.take(280),
                                    url = absGoto,
                                    snippet = combinedSnippet,
                                    section = if (mentionsTarget) "google_social_goto" else "google_goto",
                                    isSocialMatch = mentionsTarget
                                )
                            )
                        }
                    }
                }
            }

            // Citation pills: <a href="/goto?url=..." aria-label="Instagram · taylorswift">
            doc.select("a[href^=/goto?url=][aria-label], a[href*=/goto?url=][aria-label]").forEach { a ->
                val aria = a.attr("aria-label").replace('\u00A0', ' ').trim()
                val synthUrl = (if (destinationPlatform != null) {
                    BravePageClassifier.synthesizeSocialUrlFromCardText(
                        title = aria,
                        sourceHeader = aria,
                        snippet = "",
                        destinationPlatform = destinationPlatform
                    )
                } else {
                    BravePageClassifier.synthesizeAnySocialUrlFromCardText(
                        title = aria,
                        sourceHeader = aria,
                        snippet = ""
                    )
                }) ?: return@forEach
                val key = normalizeUrlKey(synthUrl)
                if (seenOutbound.add(key)) {
                    outboundLines.add("${aria.take(120)} -> $synthUrl")
                }
                if (seenUrls.add(key)) {
                    results.add(
                        SearchResultItem(
                            position = results.size + 1,
                            title = aria.take(280),
                            url = synthUrl,
                            snippet = "Google citation link",
                            section = "google_citation_pill",
                            isSocialMatch = true
                        )
                    )
                }
            }
        }

        // Pass 2: Extract ALL outbound anchors across the entire HTML document (unwrapping Google redirects!)
        val anchors = doc.select("a[href], a[data-surl], a[data-href], a[data-rw]")
        for (a in anchors) {
            val rawHref = a.attr("data-surl")
                .ifBlank { a.attr("data-href") }
                .ifBlank { a.attr("data-rw") }
                .ifBlank { a.absUrl("href").ifBlank { a.attr("href") } }
                .trim()
            val href = if (searchEngine == SearchEngine.GOOGLE) {
                BravePageClassifier.unwrapGoogleRedirectUrl(rawHref)
            } else {
                rawHref
            }
            if (!isOutboundResultUrl(href)) continue
            val key = normalizeUrlKey(href)

            val label = a.selectFirst("h1, h2, h3, h4, .title, .snippet-title")?.text()?.trim()
                .orEmpty()
                .ifBlank { a.attr("aria-label").trim() }
                .ifBlank { a.text().trim() }

            if (seenOutbound.add(key)) {
                outboundLines.add(if (label.isNotBlank()) "${label.take(120)} -> $href" else href)
            }

            if (key in seenUrls) continue
            val parent = a.parent()?.parent() ?: a.parent()
            val snippet = parent?.selectFirst(".VwiC3b, .yXK7lf, p, .snippet-description, .description, [class*=desc], [class*=snippet]")
                ?.text()?.trim().orEmpty()
                .let { if (it == label) "" else it }
                .take(700)

            val isSocial = UsernameValidator.isTargetPlatformUrl(href, destinationPlatform)
            seenUrls.add(key)
            results.add(
                SearchResultItem(
                    position = results.size + 1,
                    title = label.ifBlank { href }.take(280),
                    url = href,
                    snippet = snippet,
                    section = if (isSocial) "social_link" else "anchor",
                    isSocialMatch = isSocial
                )
            )
        }

        // Pass 3: Meta tags & JSON-LD structured data
        val metaLines = mutableListOf<String>()
        doc.select("meta[name], meta[property]").forEach { meta ->
            val key = meta.attr("name").ifBlank { meta.attr("property") }.trim()
            val value = meta.attr("content").trim()
            if (key.isNotBlank() && value.isNotBlank()) {
                metaLines.add("$key: ${value.take(300)}")
            }
        }
        doc.select("script[type=application/ld+json]").forEach { script ->
            val data = script.data().trim()
            if (data.isNotBlank()) metaLines.add("JSON-LD: ${data.take(3_000)}")
        }

        // Pass 4: Decode plain, JSON-escaped (\/, \u002f, \u003d), and URL-encoded (%3A%2F%2F)
        // social URLs embedded inside Brave/Google hydration scripts!
        val decodedHtml = decodeEscapedUrls(html)
        val targetRegex = when (destinationPlatform) {
            SocialPlatform.INSTAGRAM -> Regex("https?://(?:www\\.|m\\.)?instagram\\.com/[A-Za-z0-9._\\-/%?=&]+", RegexOption.IGNORE_CASE)
            SocialPlatform.FACEBOOK -> Regex("https?://(?:www\\.|m\\.)?facebook\\.com/[A-Za-z0-9._\\-/%?=&]+", RegexOption.IGNORE_CASE)
            null -> Regex("https?://(?:www\\.|m\\.|mobile\\.|old\\.|open\\.|en\\.)?(?:instagram\\.com|facebook\\.com|youtube\\.com|tiktok\\.com|x\\.com|twitter\\.com|threads\\.net|threads\\.com|snapchat\\.com|linkedin\\.com|reddit\\.com|twitch\\.tv|t\\.me|bsky\\.app|github\\.com|pinterest\\.com|spotify\\.com|imdb\\.com|linktr\\.ee|beacons\\.ai|wikipedia\\.org)/[A-Za-z0-9._\\-/%?=&@]+", RegexOption.IGNORE_CASE)
            else -> Regex("https?://(?:www\\.|m\\.)?instagram\\.com/[A-Za-z0-9._\\-/%?=&]+", RegexOption.IGNORE_CASE)
        }
        targetRegex.findAll(decodedHtml)
            .map { it.value.trimEnd('\\', '"', '\'', ')', ',', ';', '>') }
            .forEach { foundUrl ->
                val key = normalizeUrlKey(foundUrl)
                if (seenOutbound.add(key)) {
                    outboundLines.add("[script_url] -> $foundUrl")
                }
                if (seenUrls.add(key)) {
                    results.add(
                        SearchResultItem(
                            position = results.size + 1,
                            title = foundUrl,
                            url = foundUrl,
                            snippet = "Extracted from dynamic hydration script",
                            section = "script_social",
                            isSocialMatch = true
                        )
                    )
                }
            }

        // Only classify as CAPTCHA/verification when real external results were NOT found
        // AND the actual parsed DOM/visible text (not raw inline JS strings!) indicates a challenge.
        val hasRealCaptchaWidget = doc.selectFirst(
            "form#captcha-form, form[action*=/sorry/], iframe[src*=recaptcha/api2/anchor], " +
                "iframe[src*=hcaptcha], iframe[src*=turnstile], div.g-recaptcha, div.h-captcha, " +
                "div.cf-turnstile, #challenge-running, #challenge-stage"
        ) != null
        val isBraveSliderPayload = results.isEmpty() &&
            html.length < 4_000 &&
            (html.lowercase().contains("/captcha/slider") || html.lowercase().contains("sliderchallenge"))
        val textLooksLikeCaptcha = BravePageClassifier.detectCaptchaReason(
            url = "",
            pageTitle = pageTitle,
            textExcerpt = bodyText
        ) != null
        val hasGoogleResultsContainer = searchEngine == SearchEngine.GOOGLE &&
            doc.selectFirst("#rso, #search, #center_col") != null &&
            bodyText.length >= 300
        val looksLikeCaptcha = isBraveSliderPayload ||
            (results.isEmpty() && !hasGoogleResultsContainer && (hasRealCaptchaWidget || textLooksLikeCaptcha))

        return RawHtmlParseResult(
            pageTitle = pageTitle,
            results = results,
            bodyText = bodyText.take(120_000),
            outboundLinksSummary = outboundLines.joinToString("\n").take(18_000),
            metadataSummary = metaLines.joinToString("\n").take(10_000),
            looksLikeCaptcha = looksLikeCaptcha
        )
    }

    /**
     * Decodes JSON unicode/slash escapes and URL-encoded slashes/colons commonly used by
     * Google's dynamic JavaScript hydration payloads (`AF_initDataCallback`, `google.pmc`, etc.).
     */
    fun decodeEscapedUrls(raw: String): String {
        if (!raw.contains("\\/") && !raw.contains("\\u00", ignoreCase = true) &&
            !raw.contains("\\x2", ignoreCase = true) && !raw.contains("%2f", ignoreCase = true)
        ) {
            return raw
        }
        return raw
            .replace("\\/", "/")
            .replace(Regex("\\\\u002f", RegexOption.IGNORE_CASE), "/")
            .replace(Regex("\\\\u003a", RegexOption.IGNORE_CASE), ":")
            .replace(Regex("\\\\u003d", RegexOption.IGNORE_CASE), "=")
            .replace(Regex("\\\\u0026", RegexOption.IGNORE_CASE), "&")
            .replace(Regex("\\\\x2f", RegexOption.IGNORE_CASE), "/")
            .replace(Regex("\\\\x3a", RegexOption.IGNORE_CASE), ":")
            .replace(Regex("\\\\x3d", RegexOption.IGNORE_CASE), "=")
            .replace(Regex("\\\\x26", RegexOption.IGNORE_CASE), "&")
            .replace(Regex("%3a%2f%2f", RegexOption.IGNORE_CASE), "://")
            .replace(Regex("%2f", RegexOption.IGNORE_CASE), "/")
            .replace(Regex("%3d", RegexOption.IGNORE_CASE), "=")
            .replace(Regex("%26", RegexOption.IGNORE_CASE), "&")
    }

    private val GLOBAL_SOCIAL_KEYWORDS = listOf(
        "instagram", "facebook", "youtube", "tiktok", "twitter", "x.com", "threads",
        "snapchat", "linkedin", "reddit", "twitch", "telegram", "bluesky", "github",
        "pinterest", "spotify", "imdb", "wikipedia", "linktr"
    )

    private fun extractFromContainer(
        container: Element,
        position: Int,
        destinationPlatform: SocialPlatform?,
        searchEngine: SearchEngine
    ): SearchResultItem? {
        val anchor = container.select("a[href], a[data-surl], a[data-href], a[data-rw]").firstOrNull { a ->
            val raw = a.attr("data-surl")
                .ifBlank { a.attr("data-href") }
                .ifBlank { a.attr("data-rw") }
                .ifBlank { a.absUrl("href").ifBlank { a.attr("href") } }
            val href = if (searchEngine == SearchEngine.GOOGLE) {
                BravePageClassifier.unwrapGoogleRedirectUrl(raw)
            } else {
                raw
            }
            isOutboundResultUrl(href)
        } ?: return null

        val rawUrl = anchor.attr("data-surl")
            .ifBlank { anchor.attr("data-href") }
            .ifBlank { anchor.attr("data-rw") }
            .ifBlank { anchor.absUrl("href").ifBlank { anchor.attr("href") } }
            .trim()
        val url = if (searchEngine == SearchEngine.GOOGLE) {
            BravePageClassifier.unwrapGoogleRedirectUrl(rawUrl)
        } else {
            rawUrl
        }
        val title = container.selectFirst(".title, .snippet-title, h1, h2, h3, h4, [role=heading]")
            ?.text()?.trim()
            .orEmpty()
            .ifBlank { anchor.text().trim() }
            .take(280)

        if (title.isBlank()) return null

        val snippet = container.selectFirst(
            ".VwiC3b, .yXK7lf, .snippet-description, .generic-snippet, .snippet-content, .description, p, [class*=desc]"
        )?.text()?.trim().orEmpty()
            .ifBlank { container.text().replace(title, "").trim() }
            .take(800)

        val isSocial = UsernameValidator.isTargetPlatformUrl(url, destinationPlatform)
        val section = container.attr("data-type").ifBlank {
            if (container.id() == "rhs") "knowledge_panel" else "web"
        }

        return SearchResultItem(
            position = position,
            title = title,
            url = url,
            snippet = snippet,
            section = section,
            isSocialMatch = isSocial
        )
    }

    fun isOutboundResultUrl(url: String): Boolean {
        if (url.isBlank()) return false
        return try {
            val uri = URI(url)
            val scheme = uri.scheme?.lowercase() ?: return false
            if (scheme != "https" && scheme != "http") return false
            val host = uri.host?.lowercase() ?: return false
            !BravePageClassifier.isSearchEngineOwnHost(host)
        } catch (_: Exception) {
            false
        }
    }

    fun normalizeUrlKey(url: String): String {
        return url.trim()
            .lowercase()
            .substringBefore("#")
            .trimEnd('/')
    }
}
