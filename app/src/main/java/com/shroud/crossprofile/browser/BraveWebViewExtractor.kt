package com.shroud.crossprofile.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import com.shroud.crossprofile.core.model.ExtractionDiagnostics
import com.shroud.crossprofile.core.model.ExtractionLevel
import com.shroud.crossprofile.core.model.SearchEngine
import com.shroud.crossprofile.core.model.SearchResultCollection
import com.shroud.crossprofile.core.model.SearchResultItem
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.util.ImageUtils
import com.shroud.crossprofile.core.util.SafeLogger
import com.shroud.crossprofile.core.util.UsernameValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.coroutines.resume

/**
 * Shared NO-SCROLL full-webpage Brave Search extractor with strict bot-detection gating.
 *
 * Guarantees:
 * - Detects bot-detection / CAPTCHA / security-check pages immediately and refuses to scrape them.
 * - NEVER sends an empty, intermediate redirect, loading, or verification page to AI Call 2.
 * - Only scrapes the FULL webpage once [probePageState] confirms genuine Brave Search results are open.
 */
object BraveWebViewExtractor {

    private const val TAG = "BraveWebViewExtractor"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    sealed class PageState {
        data class BotDetection(val reason: String, val url: String) : PageState()
        data class SearchResultsReady(val url: String, val genuineResultCount: Int) : PageState()
        data class StillLoading(val url: String, val detail: String) : PageState()
    }

    sealed class Outcome {
        data class Success(val collection: SearchResultCollection) : Outcome()
        data class CaptchaRequired(val reason: String) : Outcome()
        data class StillLoading(val detail: String) : Outcome()
        data class Failure(val message: String, val diagnostics: ExtractionDiagnostics?) : Outcome()
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configureWebView(webView: WebView, headlessFastMode: Boolean = false) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = false
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
            if (headlessFastMode) {
                // Skip downloading images so headless Brave Search loads in < 1s
                loadsImagesAutomatically = false
                blockNetworkImage = true
            }
            val defaultUa = userAgentString
            if (defaultUa.contains("; wv")) {
                userAgentString = defaultUa.replace("; wv", "")
            }
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
    }

    /**
     * Returns an empty intercepted response for heavy non-text assets (images, fonts, video)
     * during headless fast scraping so pages load quickly without breaking search scripts.
     */
    fun shouldBlockInHeadlessMode(url: String): Boolean {
        val lower = url.lowercase().substringBefore('?')
        return lower.endsWith(".png") ||
            lower.endsWith(".jpg") ||
            lower.endsWith(".jpeg") ||
            lower.endsWith(".webp") ||
            lower.endsWith(".gif") ||
            lower.endsWith(".ico") ||
            lower.endsWith(".woff") ||
            lower.endsWith(".woff2") ||
            lower.endsWith(".ttf") ||
            lower.endsWith(".mp4") ||
            lower.endsWith(".webm") ||
            lower.contains("imgs.search.brave.com")
    }

    /**
     * Lightweight check classifying whether the current WebView page is:
     * - a bot-detection / CAPTCHA challenge,
     * - an actual Brave Search results page ready to scrape, or
     * - still loading / redirecting.
     */
    suspend fun probePageState(webView: WebView): PageState {
        val rawJson = evaluateJsString(webView, BraveDomScripts.buildPageStateProbeJs())
        if (rawJson.isBlank()) return PageState.StillLoading("", "Waiting for WebView document…")
        return withContext(Dispatchers.Default) {
            runCatching {
                val obj = json.parseToJsonElement(rawJson).jsonObject
                val url = obj["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val title = obj["pageTitle"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val hasCaptcha = obj["hasCaptcha"]?.jsonPrimitive?.booleanOrNull == true
                val captchaReason = obj["captchaReason"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val isSearchGuardLoading = obj["isSearchGuardLoading"]?.jsonPrimitive?.booleanOrNull == true
                val genuineCount = obj["genuineResultCount"]?.jsonPrimitive?.intOrNull ?: 0
                val hasResultsContainer = obj["hasResultsContainer"]?.jsonPrimitive?.booleanOrNull == true
                val visibleLen = obj["visibleTextLength"]?.jsonPrimitive?.intOrNull ?: 0

                if (isSearchGuardLoading) {
                    return@runCatching PageState.StillLoading(url, "Waiting for Google Search to finish loading…")
                }

                if (hasCaptcha || BravePageClassifier.isCaptchaUrl(url)) {
                    val reason = captchaReason.ifBlank {
                        BravePageClassifier.detectCaptchaReason(url, title, "") ?: "Verification required"
                    }
                    return@runCatching PageState.BotDetection(reason, url)
                }

                if (BravePageClassifier.isReadyToScrapeResults(
                        url = url,
                        captchaDetected = false,
                        genuineResultCount = genuineCount,
                        hasResultsContainer = hasResultsContainer,
                        visibleTextLength = visibleLen
                    )
                ) {
                    return@runCatching PageState.SearchResultsReady(url, genuineCount)
                }

                val engineName = BravePageClassifier.detectSearchEngine(url).displayName
                PageState.StillLoading(
                    url = url,
                    detail = if (!BravePageClassifier.isSearchResultsUrl(url)) {
                        "Waiting for $engineName results URL…"
                    } else {
                        "Waiting for $engineName results to finish loading…"
                    }
                )
            }.getOrElse {
                PageState.StillLoading("", "Inspecting page state…")
            }
        }
    }

    /**
     * Checks page readiness FIRST, waits briefly for normal hydration, and scrapes the ENTIRE
     * Brave Search results page in place WITHOUT scrolling down.
     *
     * Refuses to return [Outcome.Success] unless real search results are verified to be open!
     */
    suspend fun extractFullPage(
        webView: WebView,
        req: BraveSearchSessionBridge.SearchRequest,
        currentUrl: String,
        onStatus: (String) -> Unit
    ): Outcome {
        val targetHostKeyword = when (req.destinationPlatform) {
            SocialPlatform.INSTAGRAM -> "instagram.com"
            SocialPlatform.FACEBOOK -> "facebook.com"
            null -> "*"
            else -> req.destinationPlatform.hostnames.firstOrNull() ?: "*"
        }

        // Fast readiness check loop (250 ms steps — snappy, never scrapes bot page or loading redirect)
        var readyState: PageState = probePageState(webView)
        var tries = 0
        while (readyState is PageState.StillLoading && tries < 14) {
            onStatus(readyState.detail)
            delay(250L)
            readyState = probePageState(webView)
            tries++
        }

        when (readyState) {
            is PageState.BotDetection -> {
                SafeLogger.w(TAG, "Bot/CAPTCHA page detected before scraping: ${readyState.reason}")
                return Outcome.CaptchaRequired(readyState.reason)
            }
            is PageState.StillLoading -> {
                SafeLogger.i(TAG, "Page is still loading / not yet showing search results: ${readyState.detail}")
                return Outcome.StillLoading(readyState.detail)
            }
            is PageState.SearchResultsReady -> {
                onStatus("Search results ready (${readyState.genuineResultCount}) — scraping full page…")
                delay(150L)
            }
        }

        val levelsAttempted = mutableListOf<ExtractionLevel>()
        val activeEngine = BravePageClassifier.detectSearchEngine(currentUrl.ifBlank { req.searchUrl })

        // Fast path: run in-browser rendered DOM extraction FIRST (Google includes Shadow DOM +
        // redirect unwrapping + breadcrumb <cite> recovery + hydration script decoding!)
        levelsAttempted.add(ExtractionLevel.LEVEL_2_RENDERED_DOM)
        val domProbe = executeDomExtraction(webView, targetHostKeyword, activeEngine)
        if (domProbe.hasCaptcha) {
            return Outcome.CaptchaRequired(domProbe.captchaReason.ifBlank { "Human verification detected" })
        }

        // For Google Search (or whenever rendered DOM yielded < 3 results), ALSO run Jsoup over
        // full raw HTML with escaped hydration script decoding so hidden results are never missed!
        var htmlParsed: BraveHtmlScraper.RawHtmlParseResult? = null
        if (activeEngine == SearchEngine.GOOGLE || domProbe.results.size < 3) {
            levelsAttempted.add(ExtractionLevel.LEVEL_1_RAW_HTML)
            val rawHtml = evaluateJsString(webView, BraveDomScripts.CAPTURE_HTML_JS)
            htmlParsed = withContext(Dispatchers.Default) {
                BraveHtmlScraper.parse(rawHtml, req.destinationPlatform, activeEngine)
            }
            if (htmlParsed.looksLikeCaptcha) {
                return Outcome.CaptchaRequired("${activeEngine.displayName} HTML contains a verification/consent challenge.")
            }
        }

        // Final URL safety gate: refuse to send anything if not a real search results URL
        val finalUrl = domProbe.url.ifBlank { currentUrl.ifBlank { req.searchUrl } }
        if (!BravePageClassifier.isSearchResultsUrl(finalUrl)) {
            return Outcome.StillLoading("Current page is not yet on ${activeEngine.displayName} results.")
        }

        val mergedMap = linkedMapOf<String, SearchResultItem>()
        fun mergeResults(items: List<SearchResultItem>) {
            for (item in items) {
                val upgradedItem = if (activeEngine == SearchEngine.GOOGLE &&
                    BravePageClassifier.isGoogleOrganicGotoUrl(item.url)
                ) {
                    val synth = if (req.destinationPlatform != null) {
                        BravePageClassifier.synthesizeSocialUrlFromCardText(
                            title = item.title,
                            sourceHeader = "",
                            snippet = item.snippet,
                            destinationPlatform = req.destinationPlatform
                        )
                    } else {
                        BravePageClassifier.synthesizeAnySocialUrlFromCardText(
                            title = item.title,
                            sourceHeader = "",
                            snippet = item.snippet
                        )
                    }
                    if (synth != null) {
                        item.copy(url = synth, isSocialMatch = true, section = "google_social_synthesized")
                    } else {
                        item
                    }
                } else {
                    item
                }
                val key = BraveHtmlScraper.normalizeUrlKey(
                    if (BravePageClassifier.isGoogleOrganicGotoUrl(upgradedItem.url)) {
                        upgradedItem.url.substringBefore('&')
                    } else {
                        upgradedItem.url
                    }
                )
                val existing = mergedMap[key]
                if (existing == null || upgradedItem.snippet.length > existing.snippet.length) {
                    mergedMap[key] = upgradedItem.copy(position = mergedMap.size + 1)
                }
            }
        }
        mergeResults(domProbe.results)
        htmlParsed?.let { mergeResults(it.results) }

        val htmlBody = htmlParsed?.bodyText.orEmpty()
        val fullPageText = if (domProbe.visibleText.length >= htmlBody.length) {
            domProbe.visibleText
        } else {
            htmlBody
        }

        // If structured extraction yielded 0 items and visible text is sparse, wait longer.
        // If visible text is already rich (>= 300 chars), capture a viewport screenshot fallback
        // instead of stalling in StillLoading forever.
        if (mergedMap.isEmpty() && fullPageText.length < 300) {
            return Outcome.StillLoading("Waiting for actual search result links to appear…")
        }

        if (fullPageText.length >= 120) {
            levelsAttempted.add(ExtractionLevel.LEVEL_3_RENDERED_TEXT)
        }

        val combinedLinks = buildString {
            if (domProbe.outboundLinks.isNotBlank()) appendLine(domProbe.outboundLinks)
            val htmlLinks = htmlParsed?.outboundLinksSummary.orEmpty()
            if (htmlLinks.isNotBlank() && htmlLinks != domProbe.outboundLinks) {
                appendLine(htmlLinks)
            }
        }.trim().take(12_000)

        val combinedMeta = buildString {
            if (domProbe.metadata.isNotBlank()) appendLine(domProbe.metadata)
            val htmlMeta = htmlParsed?.metadataSummary.orEmpty()
            if (htmlMeta.isNotBlank() && htmlMeta != domProbe.metadata) {
                appendLine(htmlMeta)
            }
        }.trim().take(6_000)

        val rawHtmlCount = htmlParsed?.results?.size ?: 0
        val report = ExtractionCompletenessEvaluator.evaluate(
            rawHtmlResultCount = rawHtmlCount,
            renderedResults = mergedMap.values.toList(),
            visibleTextLength = fullPageText.length,
            captchaDetected = false
        )

        val screenshots = mutableListOf<ByteArray>()
        val needGoogleVisualFallback = activeEngine == SearchEngine.GOOGLE &&
            mergedMap.values.none { it.isSocialMatch } &&
            mergedMap.size < 3
        if (report.shouldCaptureScreenshot || mergedMap.isEmpty() || needGoogleVisualFallback) {
            levelsAttempted.add(ExtractionLevel.LEVEL_4_VIEWPORT_SCREENSHOT)
            onStatus("Capturing rendered search results screenshot fallback…")
            captureWebViewScreenshot(webView)?.let { screenshots.add(it) }
        }

        val finalResults = mergedMap.values.toList()
        val highestLevel = ExtractionCompletenessEvaluator.selectHighestLevel(
            rawHtmlCount = rawHtmlCount,
            domCount = domProbe.results.size,
            visibleTextLength = fullPageText.length,
            screenshotsCaptured = screenshots.size
        )

        val diagnostics = ExtractionDiagnostics(
            searchUrl = finalUrl,
            query = req.query,
            searchEngine = activeEngine,
            pageTitle = domProbe.pageTitle.ifBlank { htmlParsed?.pageTitle.orEmpty() },
            levelsAttempted = levelsAttempted.distinct(),
            highestLevelSucceeded = highestLevel,
            rawHtmlResultCount = rawHtmlCount,
            renderedDomResultCount = domProbe.results.size,
            scrollIterations = 0,
            pageHeightPx = domProbe.scrollHeight,
            visibleTextLength = fullPageText.length,
            screenshotsCaptured = screenshots.size,
            isComplete = report.isComplete || screenshots.isNotEmpty(),
            incompleteReason = report.reason,
            captchaDetected = false
        )

        val collection = SearchResultCollection(
            query = req.query,
            searchUrl = diagnostics.searchUrl,
            destinationPlatform = req.destinationPlatform,
            results = finalResults,
            renderedPageText = fullPageText,
            structuredMetadata = combinedMeta,
            outboundLinksSummary = combinedLinks,
            pageScreenshots = screenshots,
            diagnostics = diagnostics,
            searchEngine = activeEngine
        )

        SafeLogger.i(
            TAG,
            "Fast full-page scrape complete: results=${finalResults.size}, rawHtml=$rawHtmlCount, " +
                "textChars=${fullPageText.length}, linksChars=${combinedLinks.length}, screenshots=${screenshots.size}"
        )
        return Outcome.Success(collection)
    }

    private data class DomProbe(
        val pageTitle: String,
        val url: String,
        val scrollHeight: Int,
        val viewportHeight: Int,
        val hasCaptcha: Boolean,
        val captchaReason: String,
        val results: List<SearchResultItem>,
        val outboundLinks: String,
        val metadata: String,
        val visibleText: String,
        val visibleTextLength: Int
    )

    private suspend fun executeDomExtraction(
        wv: WebView,
        targetHostKeyword: String,
        engine: SearchEngine
    ): DomProbe {
        val js = BraveDomScripts.buildExtractorJsForEngine(engine, targetHostKeyword)
        val rawJson = evaluateJsString(wv, js)
        if (rawJson.isBlank()) {
            return DomProbe("", "", 0, wv.height, false, "", emptyList(), "", "", "", 0)
        }
        return withContext(Dispatchers.Default) {
            runCatching {
                val obj = json.parseToJsonElement(rawJson).jsonObject
                val destPlatform: SocialPlatform? = when {
                    targetHostKeyword == "*" -> null
                    targetHostKeyword.contains("instagram") -> SocialPlatform.INSTAGRAM
                    targetHostKeyword.contains("facebook") -> SocialPlatform.FACEBOOK
                    else -> null
                }
                val items = obj["results"]?.jsonArray?.mapIndexedNotNull { idx, elem ->
                    val ro = elem as? JsonObject ?: return@mapIndexedNotNull null
                    val url = ro["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val title = ro["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (url.isBlank() || title.isBlank()) return@mapIndexedNotNull null
                    SearchResultItem(
                        position = idx + 1,
                        title = title,
                        url = url,
                        snippet = ro["snippet"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                        section = ro["section"]?.jsonPrimitive?.contentOrNull ?: "web",
                        isSocialMatch = ro["isSocialMatch"]?.jsonPrimitive?.booleanOrNull
                            ?: UsernameValidator.isTargetPlatformUrl(url, destPlatform)
                    )
                }.orEmpty()

                DomProbe(
                    pageTitle = obj["pageTitle"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    url = obj["url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    scrollHeight = obj["scrollHeight"]?.jsonPrimitive?.intOrNull ?: 0,
                    viewportHeight = obj["viewportHeight"]?.jsonPrimitive?.intOrNull ?: wv.height,
                    hasCaptcha = obj["hasCaptcha"]?.jsonPrimitive?.booleanOrNull ?: false,
                    captchaReason = obj["captchaReason"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    results = items,
                    outboundLinks = obj["outboundLinks"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    metadata = obj["metadata"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    visibleText = obj["visibleText"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    visibleTextLength = obj["visibleTextLength"]?.jsonPrimitive?.intOrNull ?: 0
                )
            }.getOrElse {
                DomProbe("", "", 0, wv.height, false, "", emptyList(), "", "", "", 0)
            }
        }
    }

    private suspend fun captureWebViewScreenshot(wv: WebView): ByteArray? = withContext(Dispatchers.Main) {
        if (wv.width <= 0 || wv.height <= 0) return@withContext null
        runCatching {
            val bitmap = Bitmap.createBitmap(wv.width, wv.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            wv.draw(canvas)
            withContext(Dispatchers.Default) {
                try {
                    ImageUtils.bitmapToCompressedJpeg(bitmap, maxDimension = 1080, quality = 80)
                } finally {
                    bitmap.recycle()
                }
            }
        }.getOrNull()
    }

    private suspend fun evaluateJsRaw(wv: WebView, script: String): String =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                wv.evaluateJavascript(script) { result ->
                    if (cont.isActive) cont.resume(result ?: "")
                }
            }
        }

    private suspend fun evaluateJsString(wv: WebView, script: String): String {
        val raw = evaluateJsRaw(wv, script)
        if (raw.isBlank() || raw == "null") return ""
        return runCatching {
            json.parseToJsonElement(raw).jsonPrimitive.contentOrNull.orEmpty()
        }.getOrDefault(raw)
    }
}
