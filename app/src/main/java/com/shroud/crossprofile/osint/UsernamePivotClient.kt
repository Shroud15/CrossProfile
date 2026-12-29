package com.shroud.crossprofile.osint

import com.shroud.crossprofile.core.model.MultiProfileMatch
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.util.SafeLogger
import com.shroud.crossprofile.core.util.UsernameValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Tool 2 (Primary OSINT Engine): Native Kotlin Username Pivot (MIT Maigret / Sherlock patterns)
 * & Link-in-Bio / IndieWeb `rel="me"` / JSON-LD `sameAs` Crawler.
 *
 * Runs zero-Python, bounded-concurrency HTTP checks directly on Android via OkHttp + Jsoup.
 * Strictly rejects login walls, generic homepages, and false-positive 200 OK stubs.
 */
class UsernamePivotClient(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    /**
     * Fetches a public official website or Link-in-Bio page (e.g. Linktree, Beacons, Carrd, Bento)
     * and extracts verified outbound social links (`rel="me"`, JSON-LD `sameAs`, and social anchors).
     */
    suspend fun crawlWebsiteForSocials(
        url: String,
        personName: String
    ): List<MultiProfileMatch> = withContext(Dispatchers.IO) {
        val cleaned = UrlSanitizer.clean(url)
        if (!UsernameValidator.isSafeProfileUrl(cleaned, SocialPlatform.WEBSITE)) {
            return@withContext emptyList()
        }
        try {
            val (code, finalUrl, body) = executeGetLimited(cleaned)
            if (code !in 200..299 || body.isBlank()) return@withContext emptyList()
            val matches = parseSocialLinksFromHtml(body, finalUrl, personName)
            SafeLogger.i(TAG, "Link-in-Bio crawl $cleaned -> ${matches.size} verified links")
            matches
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            SafeLogger.w(TAG, "Link-in-Bio crawl failed for $cleaned: ${e.message}")
            emptyList()
        }
    }

    /**
     * Pivots a single known seed `@handle` across high-signal, low-false-positive public endpoints
     * inspired by Maigret/Sherlock (MIT), plus Linktree expansion to catch cross-platform links.
     */
    suspend fun pivotUsername(
        seedHandle: String,
        personName: String,
        skipPlatforms: Set<SocialPlatform> = emptySet()
    ): List<MultiProfileMatch> = withContext(Dispatchers.IO) {
        val handle = seedHandle.trim().removePrefix("@").substringBefore('/').substringBefore('?')
        if (!PIVOT_HANDLE_REGEX.matches(handle)) return@withContext emptyList()

        val result = withTimeoutOrNull(TOTAL_PIVOT_BUDGET_MS) {
            coroutineScope {
                val sem = Semaphore(MAX_CONCURRENT_CHECKS)
                val jobs = buildList {
                    if (SocialPlatform.BLUESKY !in skipPlatforms) {
                        add(async { sem.withPermit { checkBluesky(handle, personName) } })
                    }
                    if (SocialPlatform.GITHUB !in skipPlatforms) {
                        add(async { sem.withPermit { checkGitHub(handle, personName) } })
                    }
                    if (SocialPlatform.REDDIT !in skipPlatforms) {
                        add(async { sem.withPermit { checkReddit(handle, personName) } })
                    }
                    if (SocialPlatform.YOUTUBE !in skipPlatforms) {
                        add(async { sem.withPermit { checkYouTube(handle, personName) } })
                    }
                    if (SocialPlatform.TIKTOK !in skipPlatforms) {
                        add(async { sem.withPermit { checkTikTok(handle, personName) } })
                    }
                    if (SocialPlatform.TELEGRAM !in skipPlatforms) {
                        add(async { sem.withPermit { checkTelegram(handle, personName) } })
                    }
                    if (SocialPlatform.TWITCH !in skipPlatforms) {
                        add(async { sem.withPermit { checkTwitch(handle, personName) } })
                    }
                    if (SocialPlatform.PINTEREST !in skipPlatforms) {
                        add(async { sem.withPermit { checkPinterest(handle, personName) } })
                    }
                    // Always check Linktree because one Linktree hit expands into FB/IG/YT/TT/X/etc.!
                    add(async { sem.withPermit { checkAndExpandLinktree(handle, personName) } })
                }
                jobs.awaitAll().flatten()
            }
        }.orEmpty()

        SafeLogger.i(TAG, "Username pivot for '@$handle' -> ${result.size} matches")
        result
    }

    private suspend fun checkBluesky(handle: String, personName: String): List<MultiProfileMatch> {
        val actor = if (handle.contains('.')) handle else "$handle.bsky.social"
        val url = "https://public.api.bsky.app/xrpc/app.bsky.actor.getProfile?actor=$actor"
        return runCatching {
            val (code, _, body) = executeGetLimited(url, accept = "application/json")
            if (code != 200 || body.isBlank()) return emptyList()
            val obj = json.parseToJsonElement(body).jsonObject
            val did = obj["did"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val resolvedHandle = obj["handle"]?.jsonPrimitive?.contentOrNull ?: actor
            if (!did.startsWith("did:")) return emptyList()
            val validated = UsernameValidator.validateAndBuild(resolvedHandle, SocialPlatform.BLUESKY) ?: return emptyList()
            listOf(
                MultiProfileMatch(
                    personName = personName,
                    destinationPlatform = SocialPlatform.BLUESKY,
                    username = validated.username,
                    canonicalUrl = validated.canonicalUrl,
                    confidence = 0.84,
                    reason = "Matched Bluesky public handle",
                    sourceTag = "Username Pivot"
                )
            )
        }.getOrDefault(emptyList())
    }

    private suspend fun checkGitHub(handle: String, personName: String): List<MultiProfileMatch> {
        if (handle.contains('.') || handle.contains('_')) return emptyList()
        val url = "https://api.github.com/users/$handle"
        return runCatching {
            val (code, _, body) = executeGetLimited(url, accept = "application/vnd.github+json")
            if (code != 200 || body.isBlank()) return emptyList()
            val obj = json.parseToJsonElement(body).jsonObject
            val login = obj["login"]?.jsonPrimitive?.contentOrNull ?: return emptyList()
            if (!login.equals(handle, ignoreCase = true)) return emptyList()
            val validated = UsernameValidator.validateAndBuild(login, SocialPlatform.GITHUB) ?: return emptyList()
            listOf(
                MultiProfileMatch(
                    personName = personName,
                    destinationPlatform = SocialPlatform.GITHUB,
                    username = validated.username,
                    canonicalUrl = validated.canonicalUrl,
                    confidence = 0.80,
                    reason = "Matched GitHub handle",
                    sourceTag = "Username Pivot"
                )
            )
        }.getOrDefault(emptyList())
    }

    private suspend fun checkReddit(handle: String, personName: String): List<MultiProfileMatch> {
        if (handle.contains('.')) return emptyList()
        val url = "https://www.reddit.com/user/$handle/about.json"
        return runCatching {
            val (code, _, body) = executeGetLimited(url, accept = "application/json")
            if (code != 200 || body.isBlank()) return emptyList()
            val data = json.parseToJsonElement(body).jsonObject["data"]?.jsonObject ?: return emptyList()
            val suspended = data["is_suspended"]?.jsonPrimitive?.booleanOrNull == true
            val name = data["name"]?.jsonPrimitive?.contentOrNull ?: return emptyList()
            if (suspended || !name.equals(handle, ignoreCase = true)) return emptyList()
            val validated = UsernameValidator.validateAndBuild(name, SocialPlatform.REDDIT) ?: return emptyList()
            listOf(
                MultiProfileMatch(
                    personName = personName,
                    destinationPlatform = SocialPlatform.REDDIT,
                    username = validated.username,
                    canonicalUrl = validated.canonicalUrl,
                    confidence = 0.78,
                    reason = "Matched Reddit handle",
                    sourceTag = "Username Pivot"
                )
            )
        }.getOrDefault(emptyList())
    }

    private suspend fun checkYouTube(handle: String, personName: String): List<MultiProfileMatch> {
        val url = "https://www.youtube.com/@$handle"
        return runCatching {
            val (code, finalUrl, body) = executeGetLimited(url)
            if (code != 200 || body.isBlank()) return emptyList()
            val lower = body.lowercase()
            val confirmed = finalUrl.lowercase().contains("/@${handle.lowercase()}") &&
                (lower.contains("\"vanitychannelurl\"") || lower.contains("rel=\"canonical\" href=\"https://www.youtube.com/channel/")) &&
                !lower.contains("<title>404 not found</title>")
            if (!confirmed) return emptyList()
            val validated = UsernameValidator.validateAndBuild("@$handle", SocialPlatform.YOUTUBE) ?: return emptyList()
            listOf(
                MultiProfileMatch(
                    personName = personName,
                    destinationPlatform = SocialPlatform.YOUTUBE,
                    username = validated.username,
                    canonicalUrl = validated.canonicalUrl,
                    confidence = 0.82,
                    reason = "Matched YouTube @handle",
                    sourceTag = "Username Pivot"
                )
            )
        }.getOrDefault(emptyList())
    }

    private suspend fun checkTikTok(handle: String, personName: String): List<MultiProfileMatch> {
        val url = "https://www.tiktok.com/@$handle"
        return runCatching {
            val (code, _, body) = executeGetLimited(url)
            if (code != 200 || body.isBlank()) return emptyList()
            val marker = "\"uniqueid\":\"${handle.lowercase()}\""
            if (!body.lowercase().contains(marker)) return emptyList()
            val validated = UsernameValidator.validateAndBuild("@$handle", SocialPlatform.TIKTOK) ?: return emptyList()
            listOf(
                MultiProfileMatch(
                    personName = personName,
                    destinationPlatform = SocialPlatform.TIKTOK,
                    username = validated.username,
                    canonicalUrl = validated.canonicalUrl,
                    confidence = 0.83,
                    reason = "Matched TikTok @handle",
                    sourceTag = "Username Pivot"
                )
            )
        }.getOrDefault(emptyList())
    }

    private suspend fun checkTelegram(handle: String, personName: String): List<MultiProfileMatch> {
        if (handle.length < 4 || handle.contains('.') || handle.contains('-')) return emptyList()
        val url = "https://t.me/$handle"
        return runCatching {
            val (code, _, body) = executeGetLimited(url)
            if (code != 200 || body.isBlank()) return emptyList()
            val doc = Jsoup.parse(body, url)
            val title = doc.selectFirst(".tgme_page_title")?.text()?.trim().orEmpty()
            if (title.isBlank()) return emptyList()
            val validated = UsernameValidator.validateAndBuild(handle, SocialPlatform.TELEGRAM) ?: return emptyList()
            listOf(
                MultiProfileMatch(
                    personName = personName,
                    destinationPlatform = SocialPlatform.TELEGRAM,
                    username = validated.username,
                    canonicalUrl = validated.canonicalUrl,
                    confidence = 0.79,
                    reason = "Matched Telegram handle",
                    sourceTag = "Username Pivot"
                )
            )
        }.getOrDefault(emptyList())
    }

    private suspend fun checkTwitch(handle: String, personName: String): List<MultiProfileMatch> {
        if (handle.length < 3 || handle.contains('.') || handle.contains('-')) return emptyList()
        val url = "https://www.twitch.tv/$handle"
        return runCatching {
            val (code, _, body) = executeGetLimited(url)
            if (code != 200 || body.isBlank()) return emptyList()
            val doc = Jsoup.parse(body, url)
            val ogTitle = doc.selectFirst("meta[property=og:title]")?.attr("content").orEmpty().lowercase()
            if (!ogTitle.contains(handle.lowercase())) return emptyList()
            val validated = UsernameValidator.validateAndBuild(handle, SocialPlatform.TWITCH) ?: return emptyList()
            listOf(
                MultiProfileMatch(
                    personName = personName,
                    destinationPlatform = SocialPlatform.TWITCH,
                    username = validated.username,
                    canonicalUrl = validated.canonicalUrl,
                    confidence = 0.78,
                    reason = "Matched Twitch channel",
                    sourceTag = "Username Pivot"
                )
            )
        }.getOrDefault(emptyList())
    }

    private suspend fun checkPinterest(handle: String, personName: String): List<MultiProfileMatch> {
        if (handle.length < 3 || handle.contains('.') || handle.contains('-')) return emptyList()
        val url = "https://www.pinterest.com/$handle/"
        return runCatching {
            val (code, finalUrl, body) = executeGetLimited(url)
            if (code != 200 || body.isBlank()) return emptyList()
            val doc = Jsoup.parse(body, finalUrl)
            val canonical = doc.selectFirst("link[rel=canonical]")?.attr("href").orEmpty().lowercase()
            if (!canonical.contains("pinterest.com/${handle.lowercase()}")) return emptyList()
            val validated = UsernameValidator.validateAndBuild(handle, SocialPlatform.PINTEREST) ?: return emptyList()
            listOf(
                MultiProfileMatch(
                    personName = personName,
                    destinationPlatform = SocialPlatform.PINTEREST,
                    username = validated.username,
                    canonicalUrl = validated.canonicalUrl,
                    confidence = 0.78,
                    reason = "Matched Pinterest profile",
                    sourceTag = "Username Pivot"
                )
            )
        }.getOrDefault(emptyList())
    }

    private suspend fun checkAndExpandLinktree(handle: String, personName: String): List<MultiProfileMatch> {
        val url = "https://linktr.ee/$handle"
        return runCatching {
            val (code, finalUrl, body) = executeGetLimited(url)
            if (code != 200 || body.isBlank()) return emptyList()
            val lower = body.lowercase()
            if (lower.contains("page not found") || lower.contains("the page you’re looking for doesn’t exist") ||
                lower.contains("the page you're looking for doesn't exist")
            ) {
                return emptyList()
            }
            val expanded = parseSocialLinksFromHtml(body, finalUrl, personName).toMutableList()
            if (expanded.isNotEmpty()) {
                expanded.add(
                    MultiProfileMatch(
                        personName = personName,
                        destinationPlatform = SocialPlatform.OTHER,
                        customPlatformName = "Linktree",
                        username = handle,
                        canonicalUrl = url,
                        confidence = 0.85,
                        reason = "Link-in-Bio hub",
                        sourceTag = "Link-in-Bio"
                    )
                )
            }
            expanded
        }.getOrDefault(emptyList())
    }

    private suspend fun executeGetLimited(
        url: String,
        accept: String = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
    ): Triple<Int, String, String> {
        val req = Request.Builder()
            .url(url)
            .addHeader("User-Agent", BROWSER_LIKE_UA)
            .addHeader("Accept", accept)
            .get()
            .build()
        return suspendCancellableCoroutine { cont ->
            val call = httpClient.newCall(req)
            cont.invokeOnCancellation { runCatching { call.cancel() } }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        val body = runCatching {
                            val stream = res.body?.byteStream() ?: return@runCatching ""
                            val buf = ByteArray(MAX_RESPONSE_BYTES)
                            var total = 0
                            while (total < buf.size) {
                                val read = stream.read(buf, total, buf.size - total)
                                if (read <= 0) break
                                total += read
                            }
                            String(buf, 0, total, Charsets.UTF_8)
                        }.getOrDefault("")
                        if (cont.isActive) {
                            cont.resume(Triple(res.code, res.request.url.toString(), body))
                        }
                    }
                }
            })
        }
    }

    companion object {
        private const val TAG = "UsernamePivot"
        private const val MAX_CONCURRENT_CHECKS = 6
        private const val TOTAL_PIVOT_BUDGET_MS = 6_500L
        private const val MAX_RESPONSE_BYTES = 350_000
        private const val BROWSER_LIKE_UA = "Mozilla/5.0 (Linux; Android 14) CrossProfile/1.1 (+https://github.com/Shroud15/CrossProfile)"

        private val PIVOT_HANDLE_REGEX = Regex("^[A-Za-z0-9._\\-]{2,32}$")
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        /**
         * Pure, unit-testable HTML parser extracting verified social profiles from:
         * 1. `<a rel="me">` IndieWeb links (0.92 confidence)
         * 2. JSON-LD `sameAs` arrays (0.92 confidence)
         * 3. Standard social outbound anchors inside Link-in-Bio / official websites (0.86 confidence)
         */
        fun parseSocialLinksFromHtml(
            html: String,
            baseUrl: String,
            personName: String
        ): List<MultiProfileMatch> {
            if (html.isBlank()) return emptyList()
            val doc = Jsoup.parse(html, baseUrl)
            val seen = mutableSetOf<String>()
            val matches = mutableListOf<MultiProfileMatch>()

            fun tryAddUrl(rawUrl: String, confidence: Double, reason: String) {
                val cleaned = UrlSanitizer.clean(rawUrl.trim())
                if (!cleaned.startsWith("https://", ignoreCase = true) && !cleaned.startsWith("http://", ignoreCase = true)) {
                    return
                }
                val upgraded = if (cleaned.startsWith("http://", true)) "https://" + cleaned.substring(7) else cleaned
                val (platform, customName) = UsernameValidator.detectPlatformFromUrl(upgraded) ?: return
                // Avoid recursive self-link hubs unless meaningful
                if (platform == SocialPlatform.WEBSITE) return
                val validated = UsernameValidator.validateAndBuild(
                    rawIdentifier = null,
                    platform = platform,
                    directUrl = upgraded
                ) ?: return
                val key = "${platform.name}:${customName.orEmpty()}|${validated.username.lowercase()}"
                if (!seen.add(key)) return
                matches.add(
                    MultiProfileMatch(
                        personName = personName,
                        destinationPlatform = platform,
                        customPlatformName = customName,
                        username = validated.username,
                        canonicalUrl = validated.canonicalUrl,
                        confidence = confidence,
                        reason = reason,
                        sourceTag = "Link-in-Bio"
                    )
                )
            }

            // 1. IndieWeb rel="me" anchors (highest trust)
            doc.select("a[rel~=\\bme\\b][href], link[rel~=\\bme\\b][href]").forEach { el ->
                val href = el.absUrl("href").ifBlank { el.attr("href") }
                tryAddUrl(href, 0.92, "Verified rel=\"me\" link")
            }

            // 2. JSON-LD `sameAs` links
            doc.select("script[type=application/ld+json]").forEach { script ->
                val raw = script.data().trim()
                if (raw.isBlank() || !raw.contains("sameAs")) return@forEach
                runCatching {
                    val elem = json.parseToJsonElement(raw)
                    collectSameAsUrls(elem).forEach { url ->
                        tryAddUrl(url, 0.92, "JSON-LD sameAs")
                    }
                }
            }

            // 3. Standard social profile anchors
            doc.select("a[href]").forEach { a ->
                val href = a.absUrl("href").ifBlank { a.attr("href") }
                tryAddUrl(href, 0.86, "Found on official link page")
            }

            return matches.take(18)
        }

        private fun collectSameAsUrls(element: kotlinx.serialization.json.JsonElement): List<String> {
            val out = mutableListOf<String>()
            when (element) {
                is kotlinx.serialization.json.JsonObject -> {
                    val sa = element["sameAs"]
                    when (sa) {
                        is kotlinx.serialization.json.JsonArray -> sa.forEach { item ->
                            item.jsonPrimitive.contentOrNull?.let(out::add)
                        }
                        is kotlinx.serialization.json.JsonPrimitive -> sa.contentOrNull?.let(out::add)
                        else -> Unit
                    }
                    element.values.forEach { child ->
                        if (child is kotlinx.serialization.json.JsonObject || child is kotlinx.serialization.json.JsonArray) {
                            out.addAll(collectSameAsUrls(child))
                        }
                    }
                }
                is kotlinx.serialization.json.JsonArray -> {
                    element.forEach { out.addAll(collectSameAsUrls(it)) }
                }
                else -> Unit
            }
            return out
        }
    }
}
