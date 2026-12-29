package com.shroud.crossprofile.osint

import com.shroud.crossprofile.core.model.DetectedPerson
import com.shroud.crossprofile.core.model.MultiProfileMatch
import com.shroud.crossprofile.core.model.SocialPlatform
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Coordinates CrossProfile's TWO primary open-source OSINT engines BEFORE any Google/Brave
 * WebView scraping or AI Call 2 ever runs:
 *
 * 1. **Tool 1 — Wikidata Knowledge Graph (CC0 1.0):** zero-CAPTCHA verified official handles.
 * 2. **Tool 2 — Native Kotlin Username Pivot (MIT Maigret/Sherlock patterns) + Link-in-Bio / `rel="me"` Crawler.**
 *
 * Google Search / Brave Search scraping + global AI Call 2 are strictly reserved as a fallback
 * ONLY when [needsSearchFallback] returns `true`.
 */
class GlobalOsintResolver(
    private val wikidataClient: WikidataOsintClient = WikidataOsintClient(),
    private val pivotClient: UsernamePivotClient = UsernamePivotClient()
) {
    data class PersonResolution(
        val person: DetectedPerson,
        val matches: List<MultiProfileMatch>,
        val usedWikidata: Boolean,
        val usedPivot: Boolean,
        val needsFallbackSearch: Boolean,
        val wikidataMatchCount: Int = 0,
        val pivotMatchCount: Int = 0
    )

    suspend fun resolvePerson(
        person: DetectedPerson,
        sourcePlatform: SocialPlatform?,
        multiMode: Boolean,
        onWikidataDone: (entityId: String?, matchCount: Int) -> Unit = { _, _ -> },
        onPivotStarted: (seedHandle: String?, websiteCount: Int) -> Unit = { _, _ -> },
        onPivotDone: (matchCount: Int) -> Unit = {}
    ): PersonResolution = coroutineScope {
        // Step 1: Wikidata official knowledge graph lookup (~200ms, zero CAPTCHA)
        val wikiResult = wikidataClient.lookupPerson(
            personName = person.personName,
            contextHint = person.sourceHint
        )
        onWikidataDone(wikiResult.entityId, wikiResult.matches.size)

        val collected = wikiResult.matches.toMutableList()
        val foundPlatforms = collected.map { it.destinationPlatform }.toMutableSet()
        var usedPivot = false
        var pivotFoundCount = 0

        // Step 2: Run Link-in-Bio crawl (on any official website from Wikidata) AND native username
        // pivot (on the single best observed handle) concurrently.
        val bestSeedHandle = person.visibleUsername?.takeIf { it.isNotBlank() }
            ?: wikiResult.seedHandles.firstOrNull()
        onPivotStarted(bestSeedHandle, wikiResult.officialWebsites.size)

        val crawlJob = if (wikiResult.officialWebsites.isNotEmpty()) {
            async {
                wikiResult.officialWebsites.take(2).map { siteUrl ->
                    async { pivotClient.crawlWebsiteForSocials(siteUrl, person.personName) }
                }.awaitAll().flatten()
            }
        } else null

        val pivotJob = if (!bestSeedHandle.isNullOrBlank()) {
            async {
                pivotClient.pivotUsername(
                    seedHandle = bestSeedHandle,
                    personName = person.personName,
                    skipPlatforms = foundPlatforms
                )
            }
        } else null

        crawlJob?.await()?.let { crawled ->
            if (crawled.isNotEmpty()) {
                usedPivot = true
                pivotFoundCount += crawled.size
                collected.addAll(crawled)
            }
        }
        pivotJob?.await()?.let { pivoted ->
            if (pivoted.isNotEmpty()) {
                usedPivot = true
                pivotFoundCount += pivoted.size
                collected.addAll(pivoted)
            }
        }
        onPivotDone(pivotFoundCount)

        val normalized = normalizeAndDedupeMatches(collected)
        val needsFallback = needsSearchFallback(
            matches = normalized,
            sourcePlatform = sourcePlatform,
            multiMode = multiMode
        )

        PersonResolution(
            person = person,
            matches = normalized,
            usedWikidata = wikiResult.foundAny,
            usedPivot = usedPivot,
            needsFallbackSearch = needsFallback,
            wikidataMatchCount = wikiResult.matches.size,
            pivotMatchCount = pivotFoundCount
        )
    }

    companion object {
        /**
         * Strict fallback gate:
         * - In single-profile FB ⇄ IG mode (`sourcePlatform` is FB or IG, `multiMode == false`):
         *   fallback runs ONLY IF Tool 1 + Tool 2 did NOT find the opposite core platform.
         * - In Multi-Detection or any-screen mode:
         *   fallback runs ONLY IF Tool 1 + Tool 2 found NO verified social profile (ignoring bare
         *   Wikipedia / generic website entries so resolved people strictly bypass Google/Brave).
         */
        fun needsSearchFallback(
            matches: List<MultiProfileMatch>,
            sourcePlatform: SocialPlatform?,
            multiMode: Boolean
        ): Boolean {
            if (matches.isEmpty()) return true
            if (sourcePlatform != null && sourcePlatform.isCoreSwapPlatform && !multiMode) {
                return matches.none { it.destinationPlatform == sourcePlatform.opposite() }
            }
            val hasVerifiedSocialProfile = matches.any {
                it.destinationPlatform != SocialPlatform.WIKIPEDIA &&
                    it.destinationPlatform != SocialPlatform.WEBSITE
            }
            return !hasVerifiedSocialProfile
        }

        fun normalizeAndDedupeMatches(raw: List<MultiProfileMatch>): List<MultiProfileMatch> {
            return raw
                .groupBy { it.personName.lowercase() to it.platformStorageKey() }
                .values
                .flatMap { group ->
                    val deduped = group
                        .sortedWith(
                            compareByDescending<MultiProfileMatch> { it.isTopMatch }
                                .thenByDescending { it.confidence }
                        )
                        .distinctBy { it.username.lowercase() }
                    deduped.mapIndexed { idx, item -> item.copy(isTopMatch = idx == 0) }
                }
                .sortedWith(
                    compareBy<MultiProfileMatch> { it.destinationPlatform.sortOrder }
                        .thenBy { it.platformDisplayLabel() }
                        .thenByDescending { it.isTopMatch }
                        .thenByDescending { it.confidence }
                )
        }
    }
}
