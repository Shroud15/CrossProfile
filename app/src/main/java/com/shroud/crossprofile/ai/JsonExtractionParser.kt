package com.shroud.crossprofile.ai

import com.shroud.crossprofile.browser.BravePageClassifier
import com.shroud.crossprofile.core.model.DetectedPerson
import com.shroud.crossprofile.core.model.GlobalProfileCandidate
import com.shroud.crossprofile.core.model.GlobalProfileIdentificationResult
import com.shroud.crossprofile.core.model.MultiProfileExtractionResult
import com.shroud.crossprofile.core.model.MultiProfileMatch
import com.shroud.crossprofile.core.model.ProfileCandidate
import com.shroud.crossprofile.core.model.ProfileExtractionResult
import com.shroud.crossprofile.core.model.ProfileIdentificationResult
import com.shroud.crossprofile.core.model.SearchEngine
import com.shroud.crossprofile.core.model.SearchResultCollection
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.util.UsernameValidator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Shared prompt templates and strict structured JSON parser for both Gemini and DeepSeek providers.
 */
object JsonExtractionParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun buildFirstStagePrompt(sourcePlatform: SocialPlatform): String = when (sourcePlatform) {
        SocialPlatform.FACEBOOK -> """
            You are analyzing a screenshot of an Android screen showing a Facebook profile or public page.
            Your ONLY task is to identify and extract the main profile or page name displayed at the top of the profile.
            Do NOT search for or guess the person's Instagram username.

            Ignore completely:
            - Comments, replies, and comment authors
            - Advertisements and sponsored posts
            - "People You May Know" or suggested accounts
            - Navigation labels, buttons, timestamps, reaction counts
            - Names of other people tagged in posts

            Respond with ONLY a valid JSON object matching this exact schema:
            {
              "person_name": "Full profile or page name",
              "source_platform": "FACEBOOK",
              "visible_username": "handle if visibly shown, otherwise null",
              "additional_context": "brief role/category/bio clue (max 12 words) to distinguish homonyms, or null",
              "confidence": 0.95
            }
            If no Facebook profile name is clearly visible, set "person_name" to "" and "confidence" to 0.0.
        """.trimIndent()

        SocialPlatform.INSTAGRAM -> """
            You are analyzing a screenshot of an Android screen showing an Instagram profile.
            Your ONLY task is to identify and extract the main profile's display name and visible username.
            Do NOT search for or guess the person's Facebook username.

            Ignore completely:
            - Comments, captions mentioning other users
            - Advertisements and sponsored reels
            - "Suggested for you" accounts
            - Navigation labels, buttons, follower counts, UI chrome

            Respond with ONLY a valid JSON object matching this exact schema:
            {
              "person_name": "Profile display name (or username if no display name)",
              "source_platform": "INSTAGRAM",
              "visible_username": "instagram username without @ if visible, otherwise null",
              "additional_context": "brief bio/category clue (max 12 words) to distinguish homonyms, or null",
              "confidence": 0.95
            }
            If no Instagram profile is clearly visible, set "person_name" to "" and "confidence" to 0.0.
        """.trimIndent()

        else -> """
            You are analyzing a screenshot of an Android screen showing a person, creator, or public figure.
            Your ONLY task is to identify and extract the main person's full display name and visible username (if any).

            Ignore completely:
            - Navigation labels, buttons, timestamps, UI chrome
            - Unrelated ads or background noise

            Respond with ONLY a valid JSON object matching this exact schema:
            {
              "person_name": "Full name or visible profile name",
              "source_platform": "${sourcePlatform.name}",
              "visible_username": "username without @ if visibly shown, otherwise null",
              "additional_context": "brief role/category clue (max 12 words) to distinguish homonyms, or null",
              "confidence": 0.90
            }
            If no person or profile name is identifiable, set "person_name" to "" and "confidence" to 0.0.
        """.trimIndent()
    }

    fun buildSecondStagePrompt(
        personName: String,
        sourcePlatform: SocialPlatform,
        destinationPlatform: SocialPlatform,
        scrapedContext: String,
        hasAttachedScreenshots: Boolean,
        searchEngine: SearchEngine = SearchEngine.BRAVE
    ): String {
        val engineName = searchEngine.displayName
        val screenshotNote = if (hasAttachedScreenshots) {
            "\nOne or more screenshots of the rendered $engineName results page are attached because automated text/DOM extraction was incomplete. Read all visible result titles, URLs, snippets, and handles from the attached screenshots together with the extracted text below."
        } else {
            ""
        }
        val googleHandleHint = if (searchEngine == SearchEngine.GOOGLE) {
            "\nNote for Google Search: official handles frequently appear in result titles/headers such as \"Instagram · <handle>\", \"(@<handle>)\", or AI Overview citation cards even when outbound href links are wrapped by Google."
        } else {
            ""
        }

        return """
            You are analyzing the FULL webpage data scraped from real $engineName results (loaded completely in one pass without scrolling) by the CrossProfile app to find the corresponding official ${destinationPlatform.displayName} profiles for a person discovered on ${sourcePlatform.displayName}.

            Target person: "$personName"
            Source platform: ${sourcePlatform.name}
            Destination platform: ${destinationPlatform.name}$screenshotNote$googleHandleHint

            Rules:
            1. Use ONLY the provided full scraped $engineName webpage data (structured results, outbound links, metadata/JSON-LD, full rendered text, and attached screenshot if any). Do NOT invent usernames from memory if they are not supported by the scraped webpage.
            2. Extract ALL plausible ${destinationPlatform.displayName} account usernames/slugs found in the scraped results for "$personName" (up to 6 distinct accounts), ordered from highest confidence to lowest!
            3. Mark the single best / official / verified account as "is_high_confidence": true and place it in "destination_username". All other possible matching accounts should have "is_high_confidence": false.
            4. Reject non-profile paths like /p/, /reel/, /reels/, /explore/, /pages/, /groups/, /watch/, /login/, /share/, news articles, and unrelated domains.
            5. For Instagram, return only the bare username (no leading @, no URL).
            6. For Facebook, return the bare username / public page slug, OR "profile.php?id=<digits>" if only a numeric profile URL appears.
            7. If NO ${destinationPlatform.displayName} profile appears at all in the scraped data, set "uncertain" to true, "destination_username" to null, and "candidates" to [].

            Respond with ONLY a valid JSON object matching this exact schema:
            {
              "person_name": "$personName",
              "source_platform": "${sourcePlatform.name}",
              "destination_platform": "${destinationPlatform.name}",
              "destination_username": "best_username_or_null",
              "confidence": 0.94,
              "uncertain": false,
              "reason": "Brief 1-sentence reason referencing the top matched result",
              "candidates": [
                {
                  "username": "best_username",
                  "confidence": 0.94,
                  "is_high_confidence": true,
                  "reason": "Official verified account"
                },
                {
                  "username": "possible_alt_username",
                  "confidence": 0.65,
                  "is_high_confidence": false,
                  "reason": "Possible matching profile"
                }
              ]
            }

            --- FULL SCRAPED ${engineName.uppercase()} WEBPAGE DATA ---
            $scrapedContext
        """.trimIndent()
    }

    fun parseFirstStage(
        rawText: String,
        fallbackPlatform: SocialPlatform,
        modelUsed: String
    ): ProfileExtractionResult {
        val obj = extractJsonObject(rawText)
            ?: throw IllegalArgumentException("Model did not return valid JSON for profile extraction.")

        val name = obj["person_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val platformStr = obj["source_platform"]?.jsonPrimitive?.contentOrNull
        val platform = SocialPlatform.fromString(platformStr) ?: fallbackPlatform
        val visibleUsername = obj["visible_username"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            ?.removePrefix("@")
        val context = obj["additional_context"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
        val confidence = (obj["confidence"]?.jsonPrimitive?.doubleOrNull ?: 0.0).coerceIn(0.0, 1.0)

        return ProfileExtractionResult(
            personName = name,
            sourcePlatform = platform,
            visibleUsername = visibleUsername,
            additionalContext = context,
            confidence = confidence,
            rawResponse = rawText.take(2_000),
            modelUsed = modelUsed
        )
    }

    fun buildFirstStageMultiPrompt(sourcePlatform: SocialPlatform): String = """
        You are analyzing a screenshot of an Android screen (${sourcePlatform.displayName}) in MULTI-DETECTION mode.
        Extract EVERY distinct person, creator, public figure, or profile name present in this screenshot from TWO sources:
        1. Visible text names & usernames (profile headers, captions, tags, mentions, post authors, overlaid labels).
        2. Famous celebrities or recognizable public figures visible in ANY photo or video frame in the screenshot — even if their name is NOT written as text, visually recognize them and include their real full name!

        Ignore:
        - Navigation labels, buttons, timestamps, UI chrome ("Like", "Share", "Follow", "Home", "Reels")
        - Advertisements/brand slogans unless they are the main public page
        - Duplicate mentions of the same person (deduplicate to their best canonical name)
        - Generic guesses for unknown private individuals whose name isn't shown and who aren't famous public figures

        Extract EVERY distinct person, creator, or recognizable celebrity visible in the screenshot with NO arbitrary cap (whether there are 2, 10, 20, or more — list all of them, ordered from most prominent to least prominent).
        Respond with ONLY a valid JSON object matching this exact schema:
        {
          "source_platform": "${sourcePlatform.name}",
          "people": [
            {
              "person_name": "Full Name",
              "visible_username": "handle_without_at_or_null",
              "source_hint": "profile text | mention | recognized celebrity photo",
              "confidence": 0.95
            }
          ]
        }
        If no people or celebrities can be identified, return {"source_platform": "${sourcePlatform.name}", "people": []}.
    """.trimIndent()

    fun parseFirstStageMulti(
        rawText: String,
        fallbackPlatform: SocialPlatform,
        modelUsed: String
    ): MultiProfileExtractionResult {
        val obj = extractJsonObject(rawText)
            ?: throw IllegalArgumentException("Model did not return valid JSON for multi-profile extraction.")
        val platform = SocialPlatform.fromString(obj["source_platform"]?.jsonPrimitive?.contentOrNull)
            ?: fallbackPlatform
        val arr = obj["people"] as? kotlinx.serialization.json.JsonArray
        val seen = mutableSetOf<String>()
        val people = mutableListOf<DetectedPerson>()

        if (arr != null) {
            for (elem in arr) {
                val po = elem as? JsonObject ?: continue
                val name = po["person_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (name.length < 2) continue
                val norm = name.lowercase().replace(Regex("\\s+"), " ")
                if (!seen.add(norm)) continue
                val user = po["visible_username"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                    ?.removePrefix("@")
                val hint = po["source_hint"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                val conf = (po["confidence"]?.jsonPrimitive?.doubleOrNull ?: 0.0).coerceIn(0.0, 1.0)
                if (conf >= 0.40) {
                    people.add(DetectedPerson(name, user, hint, conf))
                }
            }
        } else {
            // Graceful fallback if model returned single-object schema
            val single = parseFirstStage(rawText, platform, modelUsed)
            if (single.isUsable) {
                people.add(DetectedPerson(single.personName, single.visibleUsername, single.additionalContext, single.confidence))
            }
        }

        return MultiProfileExtractionResult(
            sourcePlatform = platform,
            people = people,
            rawResponse = rawText.take(6_000),
            modelUsed = modelUsed
        )
    }

    fun parseSecondStage(
        rawText: String,
        personName: String,
        sourcePlatform: SocialPlatform,
        destinationPlatform: SocialPlatform,
        modelUsed: String
    ): ProfileIdentificationResult {
        val obj = extractJsonObject(rawText)
            ?: throw IllegalArgumentException("Model did not return valid JSON for username identification.")

        val usernameRaw = obj["destination_username"]?.jsonPrimitive?.contentOrNull?.trim()
        val username = usernameRaw?.takeIf {
            it.isNotBlank() &&
                !it.equals("null", ignoreCase = true) &&
                !it.equals("none", ignoreCase = true) &&
                !it.equals("unknown", ignoreCase = true)
        }
        val confidence = (obj["confidence"]?.jsonPrimitive?.doubleOrNull ?: 0.0).coerceIn(0.0, 1.0)
        val uncertain = obj["uncertain"]?.jsonPrimitive?.booleanOrNull ?: (username == null)
        val reason = obj["reason"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }

        // Parse ALL candidate usernames returned by AI (deduplicated, sorted by confidence desc)
        val seenKeys = mutableSetOf<String>()
        val rawCandidates = mutableListOf<ProfileCandidate>()

        val candArray = obj["candidates"] as? JsonArray
        if (candArray != null) {
            for (elem in candArray) {
                val co = elem as? JsonObject ?: continue
                val cu = co["username"]?.jsonPrimitive?.contentOrNull?.trim() ?: continue
                if (cu.isBlank() || cu.equals("null", ignoreCase = true) || cu.equals("none", ignoreCase = true)) continue
                val key = cu.removePrefix("@").lowercase().trim('/')
                if (!seenKeys.add(key)) continue
                val cConf = (co["confidence"]?.jsonPrimitive?.doubleOrNull ?: 0.5).coerceIn(0.0, 1.0)
                val cReason = co["reason"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                val cHigh = co["is_high_confidence"]?.jsonPrimitive?.booleanOrNull ?: false
                rawCandidates.add(ProfileCandidate(cu, cConf, cReason, cHigh))
                if (rawCandidates.size >= 6) break
            }
        }

        // Guarantee primary destination_username is included if present and not marked uncertain
        if (!uncertain && username != null) {
            val key = username.removePrefix("@").lowercase().trim('/')
            if (seenKeys.add(key)) {
                rawCandidates.add(0, ProfileCandidate(username, confidence, reason, isHighConfidence = true))
            }
        }

        val sortedCandidates = rawCandidates
            .sortedWith(compareByDescending<ProfileCandidate> { it.isHighConfidence }.thenByDescending { it.confidence })
            .mapIndexed { idx, c -> c.copy(isHighConfidence = idx == 0) }

        val topCandidate = sortedCandidates.firstOrNull()
        val finalUncertain = (uncertain || username == null) && sortedCandidates.isEmpty()

        return ProfileIdentificationResult(
            personName = obj["person_name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: personName,
            sourcePlatform = sourcePlatform,
            destinationPlatform = destinationPlatform,
            destinationUsername = if (finalUncertain) null else (topCandidate?.username ?: username),
            confidence = if (sortedCandidates.isNotEmpty()) maxOf(confidence, topCandidate?.confidence ?: 0.0) else confidence,
            reason = reason ?: topCandidate?.reason,
            isUncertain = finalUncertain,
            candidates = if (finalUncertain) emptyList() else sortedCandidates,
            rawResponse = rawText.take(2_500),
            modelUsed = modelUsed
        )
    }

    /**
     * Strips Markdown code fences or leading/trailing commentary and parses the first JSON object.
     */
    fun extractJsonObject(raw: String): JsonObject? {
        val trimmed = raw.trim()
        val withoutFences = trimmed
            .replace(Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*```$"), "")
            .trim()

        runCatching {
            return json.parseToJsonElement(withoutFences).jsonObject
        }

        val start = withoutFences.indexOf('{')
        val end = withoutFences.lastIndexOf('}')
        if (start >= 0 && end > start) {
            val slice = withoutFences.substring(start, end + 1)
            runCatching {
                return json.parseToJsonElement(slice).jsonObject
            }
        }
        return null
    }

    /**
     * Merges validated AI candidates with any additional genuine profile URLs scraped from
     * Brave Search results so the user always sees ALL possible matching profiles on
     * Instagram or Facebook (capped at [maxCandidates]), with exactly one marked high-confidence.
     */
    fun mergeWithSupplementalCandidates(
        aiResult: ProfileIdentificationResult,
        collection: SearchResultCollection,
        destinationPlatform: SocialPlatform,
        maxCandidates: Int = 6
    ): List<ProfileCandidate> {
        val seen = mutableSetOf<String>()
        val merged = mutableListOf<ProfileCandidate>()

        fun tryAdd(rawUsername: String?, confidence: Double, reason: String?, preferHigh: Boolean) {
            if (merged.size >= maxCandidates) return
            val validated = UsernameValidator.validateAndBuild(rawUsername, destinationPlatform) ?: return
            val key = validated.username.lowercase()
            if (!seen.add(key)) return
            merged.add(
                ProfileCandidate(
                    username = validated.username,
                    confidence = confidence.coerceIn(0.0, 1.0),
                    reason = reason,
                    isHighConfidence = preferHigh
                )
            )
        }

        // 1. Add all AI-returned candidates first (highest confidence first)
        if (aiResult.candidates.isNotEmpty()) {
            aiResult.candidates.forEach { cand ->
                tryAdd(cand.username, cand.confidence, cand.reason, cand.isHighConfidence)
            }
        } else if (!aiResult.isUncertain && !aiResult.destinationUsername.isNullOrBlank()) {
            tryAdd(aiResult.destinationUsername, aiResult.confidence, aiResult.reason, true)
        }

        // 2. Recover any other valid target-platform profile URLs found in scraped search results
        val engineName = collection.searchEngine.displayName
        val discoveredUrls = buildList {
            collection.results.filter { it.isSocialMatch }.forEach { item ->
                add(item.url)
                BravePageClassifier.synthesizeSocialUrlFromCardText(
                    title = item.title,
                    sourceHeader = "",
                    snippet = item.snippet,
                    destinationPlatform = destinationPlatform
                )?.let { add(it) }
            }
            if (collection.outboundLinksSummary.isNotBlank()) {
                val regex = when (destinationPlatform) {
                    SocialPlatform.INSTAGRAM -> Regex("https?://(?:www\\.|m\\.)?instagram\\.com/[^\\s\"'<>)]+", RegexOption.IGNORE_CASE)
                    SocialPlatform.FACEBOOK -> Regex("https?://(?:www\\.|m\\.)?facebook\\.com/[^\\s\"'<>)]+", RegexOption.IGNORE_CASE)
                    else -> Regex("https?://[^\\s\"'<>)]+", RegexOption.IGNORE_CASE)
                }
                regex.findAll(collection.outboundLinksSummary).forEach { add(it.value) }
            }
        }
        for (url in discoveredUrls) {
            if (merged.size >= maxCandidates) break
            val handle = UsernameValidator.extractUsernameFromUrl(url, destinationPlatform) ?: continue
            tryAdd(handle, 0.42, "Found in $engineName results", preferHigh = false)
        }

        if (merged.isEmpty()) return emptyList()

        // Ensure EXACTLY ONE candidate is flagged as the highest-confidence match
        return merged
            .sortedWith(compareByDescending<ProfileCandidate> { it.isHighConfidence }.thenByDescending { it.confidence })
            .mapIndexed { idx, c -> c.copy(isHighConfidence = idx == 0) }
    }

    /**
     * True SYSTEM prompt used by Gemini (`systemInstruction`) and DeepSeek (`role: "system"`)
     * during fallback Stage 2 when Wikidata & native username/link-in-bio pivots did not suffice.
     *
     * Instructs the model to extract EVERY plausible official/matching profile across ALL social
     * platforms worldwide (Instagram, Facebook, YouTube, TikTok, X, Threads, Snapchat, LinkedIn,
     * Reddit, Twitch, Telegram, Bluesky, GitHub, Pinterest, Spotify, IMDb, Wikipedia, official
     * websites, and any OTHER platform found in the scraped results).
     */
    fun buildGlobalSecondStageSystemPrompt(): String = """
        You are CrossProfile's global social-profile extraction engine.
        Your ONLY job is to analyze FULL scraped web search results (Google Search or Brave Search) and extract ALL genuine social media, creator, developer, streaming, music, film, encyclopedic, and official profile handles for the target person or public figure across EVERY platform in the world.

        Supported platform keys (use exact uppercase key):
        INSTAGRAM, FACEBOOK, YOUTUBE, TIKTOK, X, THREADS, SNAPCHAT, LINKEDIN, REDDIT, TWITCH, TELEGRAM, BLUESKY, GITHUB, PINTEREST, SPOTIFY, IMDB, WIKIPEDIA, WEBSITE, OTHER.
        For ANY other platform found worldwide (e.g. SoundCloud, Kick, Patreon, Substack, Weibo, VK, Mastodon, Vimeo, Behance, Linktree, Beacons, Carrd, Bento, Goodreads, Letterboxd, Apple Music, ResearchGate, Google Scholar, Discord, etc.), set "platform" to "OTHER" and fill "custom_platform" with its clean name (e.g. "SoundCloud").

        Strict extraction rules:
        1. Ground EVERY result strictly in the provided scraped search results, outbound links, metadata/JSON-LD, rendered page text, and attached screenshot (if any). NEVER fabricate or guess usernames from memory that do not appear in the provided data.
        2. Extract ALL genuine profiles across ALL platforms found for the target person (up to 20 distinct profiles total), ordered from highest confidence to lowest confidence.
        3. For each platform, mark the single best / official / verified account with "is_high_confidence": true. Mark alternative or fan/lookalike matches with "is_high_confidence": false and lower confidence scores.
        4. Reject non-profile paths such as /p/, /reel/, /reels/, /watch?v=, /shorts/, /status/, /groups/, /events/, /explore/, /login/, /share/, news articles, and unrelated people with similar names.
        5. Always return bare usernames where applicable (no leading @ for Instagram/X/TikTok/Threads/Twitch/Telegram/GitHub/Pinterest; keep "profile.php?id=<digits>" for numeric Facebook URLs; keep full HTTPS "url" for every profile whenever available, especially for YOUTUBE channel IDs, LINKEDIN, SPOTIFY, IMDB, WIKIPEDIA, WEBSITE, and OTHER).
        6. For Google Search results, pay close attention to handles inside result titles/headers like "Instagram · <handle>", "TikTok · @<handle>", "YouTube · @<handle>", "(@<handle>)", and citation pills even when outbound href links are wrapped by Google.
        7. If NO social profile at all appears for the target person in the scraped data, return "uncertain": true and "profiles": [].

        Respond with ONLY a valid JSON object matching this exact schema (no markdown fences, no prose):
        {
          "person_name": "Target Person Name",
          "uncertain": false,
          "profiles": [
            {
              "platform": "INSTAGRAM",
              "custom_platform": null,
              "username": "official_handle",
              "url": "https://www.instagram.com/official_handle/",
              "confidence": 0.96,
              "is_high_confidence": true,
              "reason": "Verified official account matching scraped result"
            },
            {
              "platform": "OTHER",
              "custom_platform": "SoundCloud",
              "username": "artist-handle",
              "url": "https://soundcloud.com/artist-handle",
              "confidence": 0.85,
              "is_high_confidence": true,
              "reason": "Official SoundCloud link in results"
            }
          ]
        }
    """.trimIndent()

    fun buildGlobalSecondStageUserPrompt(
        personName: String,
        sourcePlatform: SocialPlatform?,
        scrapedContext: String,
        hasAttachedScreenshots: Boolean,
        searchEngine: SearchEngine
    ): String {
        val engineName = searchEngine.displayName
        val sourceLine = sourcePlatform?.displayName ?: "Any Screen / External App"
        val screenshotNote = if (hasAttachedScreenshots) {
            "\nNote: One or more screenshots of the rendered $engineName results page are attached because automated DOM extraction was partial. Read all visible titles, URLs, snippets, and handles from both the screenshot(s) and text below."
        } else {
            ""
        }
        return """
            Target person: "$personName"
            Discovered on: $sourceLine
            Fallback search engine: $engineName$screenshotNote

            Extract ALL social media and public profile accounts for "$personName" across Instagram, Facebook, YouTube, TikTok, X, Threads, Snapchat, LinkedIn, Reddit, Twitch, Telegram, Bluesky, GitHub, Pinterest, Spotify, IMDb, Wikipedia, official websites, and any other platform present in the scraped data below.

            --- FULL SCRAPED ${engineName.uppercase()} WEBPAGE DATA ---
            $scrapedContext
        """.trimIndent()
    }

    fun parseGlobalSecondStage(
        rawText: String,
        personName: String,
        sourcePlatform: SocialPlatform?,
        modelUsed: String
    ): GlobalProfileIdentificationResult {
        val obj = extractJsonObject(rawText)
            ?: throw IllegalArgumentException("Model did not return valid JSON for global profile extraction.")

        val uncertainFlag = obj["uncertain"]?.jsonPrimitive?.booleanOrNull ?: false
        val arr = obj["profiles"] as? JsonArray ?: (obj["candidates"] as? JsonArray)
        val seen = mutableSetOf<String>()
        val candidates = mutableListOf<GlobalProfileCandidate>()

        if (arr != null) {
            for (elem in arr) {
                val po = elem as? JsonObject ?: continue
                val platRaw = po["platform"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val customRaw = po["custom_platform"]?.jsonPrimitive?.contentOrNull
                    ?.trim()
                    ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                val rawUrl = po["url"]?.jsonPrimitive?.contentOrNull
                    ?.trim()
                    ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                val rawUser = po["username"]?.jsonPrimitive?.contentOrNull
                    ?.trim()
                    ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }

                val (detectedPlatform, detectedCustom) = when {
                    platRaw.isNotBlank() -> {
                        val p = SocialPlatform.fromString(platRaw)
                        if (p != null) p to (if (p == SocialPlatform.OTHER) (customRaw ?: platRaw.takeUnless { it.equals("OTHER", true) }) else null)
                        else SocialPlatform.OTHER to (customRaw ?: platRaw)
                    }
                    rawUrl != null -> UsernameValidator.detectPlatformFromUrl(rawUrl) ?: (SocialPlatform.OTHER to customRaw)
                    else -> continue
                }

                val validated = UsernameValidator.validateAndBuild(
                    rawIdentifier = rawUser,
                    platform = detectedPlatform,
                    directUrl = rawUrl
                ) ?: continue

                val key = "${detectedPlatform.name}:${(detectedCustom ?: customRaw).orEmpty().lowercase()}|${validated.username.lowercase()}"
                if (!seen.add(key)) continue

                val conf = (po["confidence"]?.jsonPrimitive?.doubleOrNull ?: 0.55).coerceIn(0.0, 1.0)
                val reason = po["reason"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                val isHigh = po["is_high_confidence"]?.jsonPrimitive?.booleanOrNull ?: false

                candidates.add(
                    GlobalProfileCandidate(
                        platform = detectedPlatform,
                        customPlatformName = if (detectedPlatform == SocialPlatform.OTHER) (customRaw ?: detectedCustom) else null,
                        username = validated.username,
                        url = validated.canonicalUrl,
                        confidence = conf,
                        reason = reason,
                        isHighConfidence = isHigh
                    )
                )
                if (candidates.size >= 20) break
            }
        }

        val finalUncertain = uncertainFlag && candidates.isEmpty()
        return GlobalProfileIdentificationResult(
            personName = obj["person_name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: personName,
            sourcePlatform = sourcePlatform,
            candidates = if (finalUncertain) emptyList() else candidates,
            isUncertain = finalUncertain,
            rawResponse = rawText.take(3_500),
            modelUsed = modelUsed
        )
    }

    /**
     * Merges global AI-extracted profiles with any additional verified social profile URLs
     * directly discovered in scraped search results across ALL supported platforms.
     */
    fun mergeWithGlobalSupplementalCandidates(
        aiResult: GlobalProfileIdentificationResult,
        collection: SearchResultCollection,
        maxTotal: Int = 24
    ): List<MultiProfileMatch> {
        val engineName = collection.searchEngine.displayName
        val seen = mutableSetOf<String>()
        val merged = mutableListOf<MultiProfileMatch>()

        fun tryAdd(
            platform: SocialPlatform,
            customName: String?,
            rawUser: String?,
            rawUrl: String?,
            confidence: Double,
            reason: String?,
            preferHigh: Boolean
        ) {
            if (merged.size >= maxTotal) return
            val validated = UsernameValidator.validateAndBuild(rawUser, platform, rawUrl) ?: return
            val cleanCustom = if (platform == SocialPlatform.OTHER) customName?.trim()?.takeIf { it.isNotBlank() } else null
            val key = "${platform.name}:${cleanCustom.orEmpty().lowercase()}|${validated.username.lowercase()}"
            if (!seen.add(key)) return
            merged.add(
                MultiProfileMatch(
                    personName = aiResult.personName,
                    destinationPlatform = platform,
                    customPlatformName = cleanCustom,
                    username = validated.username,
                    canonicalUrl = validated.canonicalUrl,
                    confidence = confidence.coerceIn(0.0, 1.0),
                    reason = reason,
                    isTopMatch = preferHigh,
                    sourceTag = engineName
                )
            )
        }

        aiResult.candidates.forEach { c ->
            tryAdd(c.platform, c.customPlatformName, c.username, c.url, c.confidence, c.reason, c.isHighConfidence)
        }

        val discoveredUrls = buildList {
            collection.results.forEach { item ->
                add(item.url)
                BravePageClassifier.synthesizeAnySocialUrlFromCardText(item.title, "", item.snippet)?.let(this::add)
            }
            if (collection.outboundLinksSummary.isNotBlank()) {
                Regex("https?://[^\\s\"'<>)]+", RegexOption.IGNORE_CASE)
                    .findAll(collection.outboundLinksSummary)
                    .forEach { add(it.value) }
            }
        }

        for (url in discoveredUrls) {
            if (merged.size >= maxTotal) break
            val (platform, customName) = UsernameValidator.detectPlatformFromUrl(url) ?: continue
            tryAdd(
                platform = platform,
                customName = customName,
                rawUser = null,
                rawUrl = url,
                confidence = 0.48,
                reason = "Found in $engineName results",
                preferHigh = false
            )
        }

        if (merged.isEmpty()) return emptyList()

        return merged
            .groupBy { it.platformStorageKey() }
            .values
            .flatMap { group ->
                val sorted = group.sortedWith(
                    compareByDescending<MultiProfileMatch> { it.isTopMatch }.thenByDescending { it.confidence }
                )
                sorted.mapIndexed { idx, item -> item.copy(isTopMatch = idx == 0) }
            }
            .sortedWith(
                compareBy<MultiProfileMatch> { it.destinationPlatform.sortOrder }
                    .thenBy { it.platformDisplayLabel() }
                    .thenByDescending { it.isTopMatch }
                    .thenByDescending { it.confidence }
            )
    }
}
