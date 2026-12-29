package com.shroud.crossprofile.core.util

import com.shroud.crossprofile.core.model.SocialPlatform
import java.net.URI

/**
 * Validated destination profile information safe to launch via Android Intent.
 */
data class ValidatedProfileTarget(
    val platform: SocialPlatform,
    val username: String,
    val canonicalUrl: String
)

/**
 * Strict validator for Instagram and Facebook usernames / page identifiers and direct HTTPS URLs.
 * Never trusts arbitrary URLs or malformed identifiers returned by search results or AI output.
 */
object UsernameValidator {

    private val INSTAGRAM_REGEX = Regex("^[A-Za-z0-9](?:[A-Za-z0-9._]{0,28}[A-Za-z0-9])?$")
    private val FACEBOOK_REGEX = Regex("^[A-Za-z0-9.]{3,50}$")
    private val FACEBOOK_PROFILE_ID_REGEX = Regex("^[0-9]{5,25}$")

    private val RESERVED_INSTAGRAM_PATHS = setOf(
        "p", "reel", "reels", "stories", "explore", "accounts", "direct", "about",
        "developer", "legal", "privacy", "safety", "terms", "tv", "tags", "locations",
        "directory", "oauth", "challenge", "api", "help", "support", "press", "blog",
        "jobs", "meta", "login", "signup", "emails", "settings", "download"
    )

    private val RESERVED_FACEBOOK_PATHS = setOf(
        "pages", "groups", "events", "watch", "marketplace", "gaming", "reel", "reels",
        "stories", "share", "sharer", "photo", "photos", "video", "videos", "posts",
        "login", "signup", "recover", "help", "support", "privacy", "terms", "policies",
        "settings", "about", "ads", "business", "developers", "careers", "public",
        "directory", "search", "hashtag", "notifications", "messages", "friends",
        "bookmarks", "saved", "memories", "fundraisers", "home", "index.php", "profile.php"
    )

    /**
     * Normalizes and validates an AI-returned username/identifier (or strips an accidental URL/leading @).
     */
    fun validateAndBuild(
        rawIdentifier: String?,
        platform: SocialPlatform
    ): ValidatedProfileTarget? {
        val candidate = normalizeIdentifier(rawIdentifier, platform) ?: return null
        return when (platform) {
            SocialPlatform.INSTAGRAM -> {
                if (candidate.contains("..")) return null
                if (candidate.lowercase() in RESERVED_INSTAGRAM_PATHS) return null
                if (!INSTAGRAM_REGEX.matches(candidate)) return null
                buildSafeUrl(platform, candidate)
            }
            SocialPlatform.FACEBOOK -> {
                val numericId = candidate.removePrefix("profile.php?id=")
                if (numericId != candidate && FACEBOOK_PROFILE_ID_REGEX.matches(numericId)) {
                    val url = "https://www.facebook.com/profile.php?id=$numericId"
                    return if (isSafeProfileUrl(url, platform)) {
                        ValidatedProfileTarget(platform, "profile.php?id=$numericId", url)
                    } else null
                }
                if (candidate.contains("..")) return null
                if (candidate.endsWith(".")) return null
                if (candidate.lowercase() in RESERVED_FACEBOOK_PATHS) return null
                if (!FACEBOOK_REGEX.matches(candidate)) return null
                buildSafeUrl(platform, candidate)
            }
        }
    }

    /**
     * Cleans whitespace, leading '@', trailing slashes, and extracts the path handle if a valid
     * matching-platform URL was mistakenly returned instead of a bare username.
     */
    fun normalizeIdentifier(raw: String?, platform: SocialPlatform): String? {
        if (raw.isNullOrBlank()) return null
        var cleaned = raw.trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
            .removeSurrounding("`")
            .trim()

        if (cleaned.equals("null", ignoreCase = true) ||
            cleaned.equals("none", ignoreCase = true) ||
            cleaned.equals("unknown", ignoreCase = true) ||
            cleaned.equals("n/a", ignoreCase = true)
        ) return null

        if (cleaned.startsWith("http://", ignoreCase = true) ||
            cleaned.startsWith("https://", ignoreCase = true)
        ) {
            cleaned = extractUsernameFromUrl(cleaned, platform) ?: return null
        }

        cleaned = cleaned
            .removePrefix("@")
            .substringBefore("#")
            .trim('/')

        // Allow profile.php?id=<digits> for Facebook only
        if (platform == SocialPlatform.FACEBOOK && cleaned.startsWith("profile.php?id=", ignoreCase = true)) {
            val id = cleaned.substringAfter("id=").substringBefore("&")
            return if (FACEBOOK_PROFILE_ID_REGEX.matches(id)) "profile.php?id=$id" else null
        }

        cleaned = cleaned
            .substringBefore("?")
            .substringBefore("/")
            .trim()

        return cleaned.takeIf { it.isNotBlank() }
    }

    /**
     * Extracts a username from a URL strictly belonging to [platform].
     */
    fun extractUsernameFromUrl(url: String, platform: SocialPlatform): String? {
        return try {
            val uri = URI(url.trim())
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "https" && scheme != "http") return null
            val host = uri.host?.lowercase() ?: return null
            if (host !in platform.hostnames && !host.endsWith(".${platform.name.lowercase()}.com")) {
                return null
            }

            val segments = (uri.path ?: "").split('/').filter { it.isNotBlank() }
            if (segments.isEmpty()) return null

            val first = segments.first()
            if (platform == SocialPlatform.FACEBOOK && first.equals("profile.php", ignoreCase = true)) {
                val idParam = (uri.query ?: "")
                    .split('&')
                    .firstOrNull { it.startsWith("id=") }
                    ?.substringAfter("id=")
                return if (idParam != null && FACEBOOK_PROFILE_ID_REGEX.matches(idParam)) {
                    "profile.php?id=$idParam"
                } else null
            }

            if (platform == SocialPlatform.FACEBOOK && first.equals("people", ignoreCase = true) && segments.size >= 3) {
                val numeric = segments[2]
                if (FACEBOOK_PROFILE_ID_REGEX.matches(numeric)) return "profile.php?id=$numeric"
            }

            if (platform == SocialPlatform.INSTAGRAM && first.lowercase() in RESERVED_INSTAGRAM_PATHS) return null
            if (platform == SocialPlatform.FACEBOOK && first.lowercase() in RESERVED_FACEBOOK_PATHS) return null

            first
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Verifies a constructed URL has HTTPS scheme, allowed host, and clean path structure.
     */
    fun isSafeProfileUrl(url: String, platform: SocialPlatform): Boolean {
        return try {
            val uri = URI(url)
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase() ?: return false
            if (scheme != "https") return false
            if (host !in platform.hostnames) return false
            if (!uri.userInfo.isNullOrEmpty()) return false
            val path = uri.path ?: return false
            path.startsWith("/") && path.length > 1
        } catch (_: Exception) {
            false
        }
    }

    fun isTargetPlatformUrl(url: String, platform: SocialPlatform): Boolean {
        return try {
            val host = URI(url).host?.lowercase() ?: return false
            host in platform.hostnames || host.endsWith(".${platform.name.lowercase()}.com")
        } catch (_: Exception) {
            false
        }
    }

    private fun buildSafeUrl(platform: SocialPlatform, username: String): ValidatedProfileTarget? {
        val url = when (platform) {
            SocialPlatform.INSTAGRAM -> "https://www.instagram.com/$username/"
            SocialPlatform.FACEBOOK -> "https://www.facebook.com/$username/"
        }
        return if (isSafeProfileUrl(url, platform)) {
            ValidatedProfileTarget(platform, username, url)
        } else null
    }
}
