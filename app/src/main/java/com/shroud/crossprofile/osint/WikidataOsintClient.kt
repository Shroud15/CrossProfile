package com.shroud.crossprofile.osint

import com.shroud.crossprofile.core.model.MultiProfileMatch
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.util.SafeLogger
import com.shroud.crossprofile.core.util.UsernameValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Tool 1 (Primary OSINT Engine): Wikidata Public Entity & Official Social Graph Client.
 *
 * Uses Wikidata's CC0 1.0 Action API (zero API key, zero CAPTCHA, ~200ms) to resolve human-verified
 * official handles across Instagram, Facebook, YouTube, TikTok, X, Threads, Snapchat, LinkedIn,
 * Reddit, Twitch, Telegram, Bluesky, GitHub, Pinterest, Spotify, IMDb, Wikipedia, and websites.
 */
class WikidataOsintClient(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    data class WikidataResult(
        val entityId: String? = null,
        val entityLabel: String? = null,
        val matches: List<MultiProfileMatch> = emptyList(),
        val officialWebsites: List<String> = emptyList(),
        val seedHandles: List<String> = emptyList()
    ) {
        val foundAny: Boolean get() = matches.isNotEmpty()
    }

    suspend fun lookupPerson(
        personName: String,
        contextHint: String? = null
    ): WikidataResult = withContext(Dispatchers.IO) {
        val cleanedName = personName.replace(Regex("\\s+"), " ").trim()
        if (cleanedName.length < 2) return@withContext WikidataResult()

        try {
            val encoded = URLEncoder.encode(cleanedName, StandardCharsets.UTF_8.name())
            val searchUrl = "$WIKIDATA_API?action=wbsearchentities&search=$encoded&language=en&format=json&limit=5"
            val searchBody = executeGet(searchUrl)
            val qids = parseSearchQids(searchBody)
            if (qids.isEmpty()) return@withContext WikidataResult()

            val idsParam = qids.joinToString("|")
            val entitiesUrl = "$WIKIDATA_API?action=wbgetentities&ids=$idsParam&props=claims|labels|descriptions|aliases|sitelinks&languages=en&format=json"
            val entitiesBody = executeGet(entitiesUrl)
            val result = parseEntitiesForPerson(entitiesBody, cleanedName, contextHint)
            SafeLogger.i(TAG, "Wikidata lookup for '$cleanedName' -> entity=${result.entityId}, matches=${result.matches.size}")
            result
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            SafeLogger.w(TAG, "Wikidata lookup failed for '$cleanedName': ${e.message}")
            WikidataResult()
        }
    }

    private suspend fun executeGet(url: String): String {
        val req = Request.Builder()
            .url(url)
            .addHeader("User-Agent", USER_AGENT)
            .addHeader("Accept", "application/json")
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
                        if (!res.isSuccessful) {
                            if (cont.isActive) cont.resumeWithException(IOException("HTTP ${res.code}"))
                            return
                        }
                        val body = runCatching { res.body?.string().orEmpty() }.getOrDefault("")
                        if (cont.isActive) cont.resume(body)
                    }
                }
            })
        }
    }

    companion object {
        private const val TAG = "WikidataOsint"
        private const val WIKIDATA_API = "https://www.wikidata.org/w/api.php"
        private const val USER_AGENT = "CrossProfile/1.1 (https://github.com/Shroud15/CrossProfile)"

        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        // Wikidata QIDs for disambiguation/list pages (strictly rejected)
        private val REJECTED_INSTANCE_QIDS = setOf("Q4167410", "Q13406463", "Q11266439", "Q4167836")
        // Preferred QIDs (human, musical group, organization/brand/company/duo)
        private val PREFERRED_INSTANCE_QIDS = setOf("Q5", "Q215380", "Q2088357", "Q43229", "Q4830453", "Q783794", "Q1616075")

        // Official Wikidata social/identity properties
        private data class PropSpec(
            val propertyId: String,
            val platform: SocialPlatform,
            val urlPrefix: String? = null
        )

        private val SOCIAL_PROPS = listOf(
            PropSpec("P2003", SocialPlatform.INSTAGRAM),
            PropSpec("P2013", SocialPlatform.FACEBOOK),
            PropSpec("P11245", SocialPlatform.YOUTUBE, "https://www.youtube.com/@"),
            PropSpec("P2397", SocialPlatform.YOUTUBE, "https://www.youtube.com/channel/"),
            PropSpec("P7085", SocialPlatform.TIKTOK),
            PropSpec("P2002", SocialPlatform.X),
            PropSpec("P11892", SocialPlatform.THREADS),
            PropSpec("P2984", SocialPlatform.SNAPCHAT),
            PropSpec("P6634", SocialPlatform.LINKEDIN, "https://www.linkedin.com/in/"),
            PropSpec("P4265", SocialPlatform.REDDIT),
            PropSpec("P5797", SocialPlatform.TWITCH),
            PropSpec("P3789", SocialPlatform.TELEGRAM),
            PropSpec("P12361", SocialPlatform.BLUESKY),
            PropSpec("P2037", SocialPlatform.GITHUB),
            PropSpec("P3836", SocialPlatform.PINTEREST),
            PropSpec("P1902", SocialPlatform.SPOTIFY, "https://open.spotify.com/artist/"),
            PropSpec("P345", SocialPlatform.IMDB, "https://www.imdb.com/name/"),
            PropSpec("P856", SocialPlatform.WEBSITE)
        )

        private val SEED_HANDLE_PROPS = listOf("P2003", "P2002", "P7085", "P11245", "P2013", "P11892", "P2037")

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()

        internal fun parseSearchQids(rawSearchJson: String): List<String> = runCatching {
            val root = json.parseToJsonElement(rawSearchJson).jsonObject
            root["search"]?.jsonArray?.mapNotNull { elem ->
                elem.jsonObject["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("Q") }
            }.orEmpty().distinct().take(5)
        }.getOrDefault(emptyList())

        /**
         * Pure, unit-testable parser selecting the best matching Wikidata entity for [personName]
         * and extracting validated official social handles across all supported platforms.
         */
        fun parseEntitiesForPerson(
            rawEntitiesJson: String,
            personName: String,
            contextHint: String? = null
        ): WikidataResult {
            val root = runCatching { json.parseToJsonElement(rawEntitiesJson).jsonObject }.getOrNull()
                ?: return WikidataResult()
            val entities = root["entities"] as? JsonObject ?: return WikidataResult()

            val targetNorm = normalizeName(personName)
            val hintTokens = contextHint?.lowercase()
                ?.split(Regex("[^a-z0-9]+"))
                ?.filter { it.length >= 3 }
                .orEmpty()

            var bestScore = -1
            var bestEntityId: String? = null
            var bestLabel: String? = null
            var bestObj: JsonObject? = null

            for ((qid, value) in entities) {
                val obj = value as? JsonObject ?: continue
                val claims = obj["claims"] as? JsonObject ?: JsonObject(emptyMap())
                val instanceQids = extractClaimEntityIds(claims, "P31")
                if (instanceQids.any { it in REJECTED_INSTANCE_QIDS }) continue

                val label = obj["labels"]?.jsonObject?.get("en")?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull.orEmpty()
                val description = obj["descriptions"]?.jsonObject?.get("en")?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull.orEmpty()
                val aliases = obj["aliases"]?.jsonObject?.get("en")?.jsonArray
                    ?.mapNotNull { it.jsonObject["value"]?.jsonPrimitive?.contentOrNull }
                    .orEmpty()

                val labelNorm = normalizeName(label)
                val aliasNorms = aliases.map { normalizeName(it) }
                val socialCount = SOCIAL_PROPS.count { claims.containsKey(it.propertyId) }

                var score = 0
                when {
                    labelNorm == targetNorm -> score += 100
                    aliasNorms.any { it == targetNorm } -> score += 85
                    labelNorm.contains(targetNorm) || targetNorm.contains(labelNorm) && labelNorm.length >= 4 -> score += 45
                    else -> {
                        val tTokens = targetNorm.split(' ').filter { it.length >= 2 }.toSet()
                        val lTokens = labelNorm.split(' ').filter { it.length >= 2 }.toSet()
                        val overlap = tTokens.intersect(lTokens).size
                        if (tTokens.isNotEmpty() && overlap == tTokens.size) score += 60
                        else if (overlap >= 1 && socialCount > 0) score += overlap * 15
                    }
                }

                if (instanceQids.contains("Q5")) score += 40 // Human
                else if (instanceQids.any { it in PREFERRED_INSTANCE_QIDS }) score += 25
                score += (socialCount.coerceAtMost(8)) * 8

                val descLower = description.lowercase()
                if (hintTokens.isNotEmpty()) {
                    score += hintTokens.count { descLower.contains(it) } * 10
                }
                // Strongly reject obvious non-person media items unless they are the only match with socials
                if (instanceQids.none { it in PREFERRED_INSTANCE_QIDS } && socialCount == 0) {
                    score -= 30
                }

                if (score > bestScore && score >= 50) {
                    bestScore = score
                    bestEntityId = qid
                    bestLabel = label.ifBlank { personName }
                    bestObj = obj
                }
            }

            val chosen = bestObj ?: return WikidataResult()
            val claims = chosen["claims"] as? JsonObject ?: JsonObject(emptyMap())
            val seen = mutableSetOf<String>()
            val matches = mutableListOf<MultiProfileMatch>()
            val websites = mutableListOf<String>()
            val seeds = mutableListOf<String>()

            for (spec in SOCIAL_PROPS) {
                val values = extractClaimStrings(claims, spec.propertyId)
                for (rawVal in values) {
                    val trimmed = rawVal.trim()
                    if (trimmed.isEmpty()) continue
                    if (spec.propertyId in SEED_HANDLE_PROPS && !trimmed.startsWith("http", ignoreCase = true) && !trimmed.contains('/')) {
                        seeds.add(trimmed.removePrefix("@"))
                    }
                    val directUrl = when {
                        spec.platform == SocialPlatform.WEBSITE -> UrlSanitizer.clean(
                            if (trimmed.startsWith("http://", true)) "https://" + trimmed.substring(7) else trimmed
                        )
                        spec.propertyId == "P2397" -> "https://www.youtube.com/channel/$trimmed"
                        spec.propertyId == "P11245" -> "https://www.youtube.com/@${trimmed.removePrefix("@")}"
                        spec.propertyId == "P6634" && !trimmed.contains('/') -> "https://www.linkedin.com/in/$trimmed/"
                        spec.propertyId == "P1902" && !trimmed.contains('/') -> "https://open.spotify.com/artist/$trimmed"
                        spec.propertyId == "P345" && !trimmed.contains('/') -> "https://www.imdb.com/name/$trimmed/"
                        else -> null
                    }
                    val validated = UsernameValidator.validateAndBuild(
                        rawIdentifier = if (spec.platform == SocialPlatform.WEBSITE) null else trimmed,
                        platform = spec.platform,
                        directUrl = directUrl
                    ) ?: continue

                    if (spec.platform == SocialPlatform.WEBSITE) {
                        websites.add(validated.canonicalUrl)
                    }

                    val dedupeKey = "${spec.platform.name}|${validated.username.lowercase()}"
                    if (seen.add(dedupeKey)) {
                        matches.add(
                            MultiProfileMatch(
                                personName = personName,
                                destinationPlatform = spec.platform,
                                username = validated.username,
                                canonicalUrl = validated.canonicalUrl,
                                confidence = if (spec.platform == SocialPlatform.WEBSITE) 0.94 else 0.97,
                                reason = "Official via Wikidata ($bestEntityId)",
                                isTopMatch = true,
                                sourceTag = "Wikidata"
                            )
                        )
                    }
                }
            }

            // Include English Wikipedia sitelink when present
            val enWikiTitle = chosen["sitelinks"]?.jsonObject?.get("enwiki")?.jsonObject
                ?.get("title")?.jsonPrimitive?.contentOrNull?.trim()
            if (!enWikiTitle.isNullOrBlank()) {
                val slug = enWikiTitle.replace(' ', '_')
                val wikiUrl = "https://en.wikipedia.org/wiki/${URLEncoder.encode(slug, StandardCharsets.UTF_8.name()).replace("%2F", "/")}"
                val validated = UsernameValidator.validateAndBuild(enWikiTitle, SocialPlatform.WIKIPEDIA, wikiUrl)
                if (validated != null && seen.add("WIKIPEDIA|${validated.username.lowercase()}")) {
                    matches.add(
                        MultiProfileMatch(
                            personName = personName,
                            destinationPlatform = SocialPlatform.WIKIPEDIA,
                            username = validated.username,
                            canonicalUrl = validated.canonicalUrl,
                            confidence = 0.96,
                            reason = "Wikipedia article ($bestEntityId)",
                            isTopMatch = true,
                            sourceTag = "Wikidata"
                        )
                    )
                }
            }

            return WikidataResult(
                entityId = bestEntityId,
                entityLabel = bestLabel,
                matches = matches,
                officialWebsites = websites.distinct().take(3),
                seedHandles = seeds.distinct().take(2)
            )
        }

        private fun extractClaimStrings(claims: JsonObject, propId: String): List<String> {
            val arr = claims[propId] as? JsonArray ?: return emptyList()
            return arr.mapNotNull { stmt ->
                val snak = stmt.jsonObject["mainsnak"]?.jsonObject ?: return@mapNotNull null
                val rank = stmt.jsonObject["rank"]?.jsonPrimitive?.contentOrNull
                if (rank == "deprecated") return@mapNotNull null
                val dv = snak["datavalue"]?.jsonObject ?: return@mapNotNull null
                dv["value"]?.jsonPrimitive?.contentOrNull
            }
        }

        private fun extractClaimEntityIds(claims: JsonObject, propId: String): Set<String> {
            val arr = claims[propId] as? JsonArray ?: return emptySet()
            return arr.mapNotNull { stmt ->
                val dv = stmt.jsonObject["mainsnak"]?.jsonObject?.get("datavalue")?.jsonObject ?: return@mapNotNull null
                dv["value"]?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull
            }.toSet()
        }

        private fun normalizeName(s: String): String =
            s.lowercase()
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
    }
}
