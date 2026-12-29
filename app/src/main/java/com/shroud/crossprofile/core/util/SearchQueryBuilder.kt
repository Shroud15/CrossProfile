package com.shroud.crossprofile.core.util

import com.shroud.crossprofile.core.model.SearchEngine
import com.shroud.crossprofile.core.model.SocialPlatform
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Constructs embedded web search queries and URLs (Brave Search or Google Search).
 * Uses real website URLs inside WebView — NO commercial search APIs.
 */
object SearchQueryBuilder {

    const val BRAVE_SEARCH_ORIGIN = "https://search.brave.com"
    const val GOOGLE_SEARCH_ORIGIN = "https://www.google.com"

    /**
     * Builds the search query sent to the selected search engine's actual website.
     * Example (Facebook -> Instagram): "Example Celebrity Instagram official profile"
     * Example (Instagram -> Facebook): "Example Celebrity Facebook official profile"
     */
    fun buildQuery(
        personName: String,
        sourcePlatform: SocialPlatform,
        destinationPlatform: SocialPlatform = sourcePlatform.opposite()
    ): String {
        val sanitized = personName
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(100)

        return "$sanitized ${destinationPlatform.displayName} official profile"
    }

    /**
     * Builds the global multi-platform fallback search query used strictly when Wikidata and
     * native username/link-in-bio pivots do not yield sufficient results.
     */
    fun buildAllSocialsQuery(
        personName: String,
        visibleUsername: String? = null
    ): String {
        val sanitized = personName
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(90)
        val cleanHandle = visibleUsername
            ?.trim()
            ?.removePrefix("@")
            ?.takeIf { it.length in 3..28 && !sanitized.contains(it, ignoreCase = true) }
        return if (cleanHandle != null) {
            "$sanitized $cleanHandle official Instagram Facebook YouTube TikTok X social profiles"
        } else {
            "$sanitized official Instagram Facebook YouTube TikTok X social profiles"
        }
    }

    /**
     * Builds the real web search URL for the selected [SearchEngine].
     */
    fun buildSearchUrl(query: String, engine: SearchEngine = SearchEngine.BRAVE): String {
        val encoded = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name())
        return when (engine) {
            SearchEngine.BRAVE -> "$BRAVE_SEARCH_ORIGIN/search?q=$encoded&source=web"
            SearchEngine.GOOGLE -> "$GOOGLE_SEARCH_ORIGIN/search?q=$encoded&hl=en&pws=0&num=10"
        }
    }

    /**
     * Builds the real Brave Search web URL. Does NOT use any Brave Search API endpoint.
     */
    fun buildBraveSearchUrl(query: String): String = buildSearchUrl(query, SearchEngine.BRAVE)

    /**
     * Builds the real Google Search web URL. Does NOT use any Google Search API endpoint.
     */
    fun buildGoogleSearchUrl(query: String): String = buildSearchUrl(query, SearchEngine.GOOGLE)
}
