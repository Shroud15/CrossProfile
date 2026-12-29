package com.shroud.crossprofile.core.util

import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.osint.UrlSanitizer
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
 * Strict validator for social usernames / identifiers and HTTPS URLs across ALL supported
 * global platforms. Never trusts arbitrary schemes, local/private IPs, or malformed handles.
 */
object UsernameValidator {

    private val INSTAGRAM_REGEX = Regex("^[A-Za-z0-9](?:[A-Za-z0-9._]{0,28}[A-Za-z0-9])?$")
    private val FACEBOOK_REGEX = Regex("^[A-Za-z0-9.]{3,50}$")
    private val FACEBOOK_PROFILE_ID_REGEX = Regex("^[0-9]{5,25}$")
    private val X_REGEX = Regex("^[A-Za-z0-9_]{1,15}$")
    private val GENERIC_HANDLE_REGEX = Regex("^[A-Za-z0-9._\\-]{2,64}$")
    private val YOUTUBE_CHANNEL_ID_REGEX = Regex("^UC[A-Za-z0-9_\\-]{18,30}$")
    private val YOUTUBE_HANDLE_REGEX = Regex("^@[A-Za-z0-9._\\-]{2,35}$")
    private val TELEGRAM_REGEX = Regex("^[A-Za-z0-9_]{4,32}$")
    private val GITHUB_REGEX = Regex("^[A-Za-z0-9](?:[A-Za-z0-9\\-]{0,37}[A-Za-z0-9])?$")
    private val IMDB_ID_REGEX = Regex("^nm[0-9]{4,10}$")
    private val SPOTIFY_ID_REGEX = Regex("^[A-Za-z0-9]{15,30}$")
    private val BLUESKY_REGEX = Regex("^[A-Za-z0-9._\\-]{3,80}$")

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

    private val RESERVED_YOUTUBE_PATHS = setOf(
        "watch", "shorts", "results", "feed", "playlist", "embed", "live", "gaming",
        "music", "premium", "account", "about", "howyoutubeworks", "intl", "channel", "c", "user"
    )

    private val RESERVED_TIKTOK_PATHS = setOf(
        "discover", "explore", "foryou", "following", "live", "tag", "music", "login",
        "signup", "upload", "about", "legal", "privacy", "safety", "business", "embed", "search"
    )

    private val RESERVED_X_PATHS = setOf(
        "home", "explore", "search", "i", "intent", "hashtag", "login", "signup", "settings",
        "messages", "notifications", "compose", "share", "tos", "privacy", "about", "who_to_follow"
    )

    private val RESERVED_TWITCH_PATHS = setOf(
        "directory", "videos", "downloads", "jobs", "p", "settings", "login", "signup",
        "search", "subscriptions", "inventory", "drops", "turbo", "prime"
    )

    private val RESERVED_TELEGRAM_PATHS = setOf(
        "s", "share", "addstickers", "addtheme", "joinchat", "proxy", "socks", "iv", "c",
        "login", "dl", "setlanguage"
    )

    private val RESERVED_GITHUB_PATHS = setOf(
        "topics", "explore", "features", "pricing", "login", "signup", "orgs", "marketplace",
        "settings", "search", "sponsors", "collections", "events", "trending", "about", "site", "enterprise"
    )

    private val RESERVED_PINTEREST_PATHS = setOf(
        "pin", "ideas", "search", "today", "login", "signup", "business", "settings", "categories", "_tools"
    )

    private val RESERVED_LINKEDIN_TYPES = setOf("in", "company", "pub", "school")

    private val SEARCH_ENGINE_HOSTS = setOf(
        "google.com", "www.google.com", "m.google.com", "consent.google.com",
        "search.brave.com", "brave.com", "www.brave.com", "bing.com", "www.bing.com",
        "duckduckgo.com", "yahoo.com", "search.yahoo.com", "yandex.com"
    )

    private val CUSTOM_PLATFORM_DOMAIN_NAMES = mapOf(
        "soundcloud.com" to "SoundCloud",
        "kick.com" to "Kick",
        "patreon.com" to "Patreon",
        "substack.com" to "Substack",
        "weibo.com" to "Weibo",
        "vk.com" to "VK",
        "vimeo.com" to "Vimeo",
        "dribbble.com" to "Dribbble",
        "behance.net" to "Behance",
        "medium.com" to "Medium",
        "deviantart.com" to "DeviantArt",
        "tumblr.com" to "Tumblr",
        "discord.gg" to "Discord",
        "discord.com" to "Discord",
        "linktr.ee" to "Linktree",
        "beacons.ai" to "Beacons",
        "carrd.co" to "Carrd",
        "bento.me" to "Bento",
        "allmylinks.com" to "AllMyLinks",
        "bio.link" to "Bio.link",
        "solo.to" to "Solo.to",
        "ko-fi.com" to "Ko-fi",
        "buymeacoffee.com" to "BuyMeACoffee",
        "bandcamp.com" to "Bandcamp",
        "apple.com" to "Apple Music",
        "music.apple.com" to "Apple Music",
        "mastodon.social" to "Mastodon",
        "onlyfans.com" to "OnlyFans",
        "cameo.com" to "Cameo",
        "crunchbase.com" to "Crunchbase",
        "goodreads.com" to "Goodreads",
        "letterboxd.com" to "Letterboxd",
        "flickr.com" to "Flickr",
        "500px.com" to "500px",
        "stackoverflow.com" to "Stack Overflow",
        "gitlab.com" to "GitLab",
        "huggingface.co" to "Hugging Face",
        "kaggle.com" to "Kaggle",
        "scholar.google.com" to "Google Scholar",
        "researchgate.net" to "ResearchGate",
        "orcid.org" to "ORCID"
    )

    /**
     * Backward-compatible validator for any [SocialPlatform].
     */
    fun validateAndBuild(
        rawIdentifier: String?,
        platform: SocialPlatform
    ): ValidatedProfileTarget? = validateAndBuild(rawIdentifier, platform, directUrl = null)

    /**
     * Normalizes and validates an identifier (and optional direct HTTPS URL) for any [SocialPlatform].
     */
    fun validateAndBuild(
        rawIdentifier: String?,
        platform: SocialPlatform,
        directUrl: String?
    ): ValidatedProfileTarget? {
        val cleanedDirect = directUrl?.trim()?.takeIf {
            it.isNotBlank() && !it.equals("null", ignoreCase = true)
        }?.let { UrlSanitizer.clean(it) }

        // If a safe direct URL is supplied for WEBSITE / WIKIPEDIA / OTHER, prefer it directly
        if (platform == SocialPlatform.WEBSITE || platform == SocialPlatform.OTHER) {
            val candidateUrl = cleanedDirect
                ?: rawIdentifier?.trim()?.takeIf { it.startsWith("https://", ignoreCase = true) }
                    ?.let { UrlSanitizer.clean(it) }
                ?: return null
            if (!isSafeProfileUrl(candidateUrl, platform)) return null
            val displayHandle = rawIdentifier?.trim()
                ?.takeIf { it.isNotBlank() && !it.startsWith("http", ignoreCase = true) && !it.equals("null", true) }
                ?: deriveDisplayLabelFromUrl(candidateUrl)
            return ValidatedProfileTarget(platform, displayHandle, candidateUrl)
        }

        if (platform == SocialPlatform.WIKIPEDIA) {
            val url = if (cleanedDirect != null && isSafeProfileUrl(cleanedDirect, SocialPlatform.WIKIPEDIA)) {
                cleanedDirect
            } else {
                val slug = rawIdentifier?.trim()
                    ?.takeIf { it.isNotBlank() && !it.equals("null", true) }
                    ?.let {
                        if (it.startsWith("http", ignoreCase = true)) extractUsernameFromUrl(it, platform) else it
                    }
                    ?.replace(' ', '_')
                    ?.trim('/')
                    ?: return null
                "https://en.wikipedia.org/wiki/$slug"
            }
            if (!isSafeProfileUrl(url, SocialPlatform.WIKIPEDIA)) return null
            val label = extractUsernameFromUrl(url, SocialPlatform.WIKIPEDIA)?.replace('_', ' ') ?: rawIdentifier.orEmpty()
            return ValidatedProfileTarget(SocialPlatform.WIKIPEDIA, label, url)
        }

        val source = rawIdentifier?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            ?: cleanedDirect
            ?: return null
        val candidate = normalizeIdentifier(source, platform)
            ?: (cleanedDirect?.let { normalizeIdentifier(it, platform) })
            ?: return null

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
            SocialPlatform.YOUTUBE -> {
                val url = when {
                    YOUTUBE_CHANNEL_ID_REGEX.matches(candidate) -> "https://www.youtube.com/channel/$candidate"
                    candidate.startsWith("channel/", ignoreCase = true) -> {
                        val id = candidate.substringAfter('/').substringBefore('/')
                        if (!YOUTUBE_CHANNEL_ID_REGEX.matches(id)) return null
                        "https://www.youtube.com/channel/$id"
                    }
                    candidate.startsWith("c/", ignoreCase = true) || candidate.startsWith("user/", ignoreCase = true) -> {
                        val prefix = candidate.substringBefore('/').lowercase()
                        val name = candidate.substringAfter('/').substringBefore('/')
                        if (!GENERIC_HANDLE_REGEX.matches(name)) return null
                        "https://www.youtube.com/$prefix/$name"
                    }
                    else -> {
                        val bare = candidate.removePrefix("@")
                        if (bare.lowercase() in RESERVED_YOUTUBE_PATHS) return null
                        if (!YOUTUBE_HANDLE_REGEX.matches("@$bare")) return null
                        "https://www.youtube.com/@$bare"
                    }
                }
                val displayUser = when {
                    url.contains("/channel/") -> url.substringAfter("/channel/")
                    url.contains("/@") -> url.substringAfter("/@")
                    else -> candidate.substringAfter('/')
                }
                if (isSafeProfileUrl(url, platform)) ValidatedProfileTarget(platform, displayUser, url) else null
            }
            SocialPlatform.TIKTOK -> {
                val bare = candidate.removePrefix("@")
                if (bare.lowercase() in RESERVED_TIKTOK_PATHS) return null
                if (!Regex("^[A-Za-z0-9._]{2,24}$").matches(bare)) return null
                if (bare.contains("..")) return null
                buildSafeUrl(platform, bare)
            }
            SocialPlatform.X -> {
                val bare = candidate.removePrefix("@")
                if (bare.lowercase() in RESERVED_X_PATHS) return null
                if (!X_REGEX.matches(bare)) return null
                buildSafeUrl(platform, bare)
            }
            SocialPlatform.THREADS -> {
                val bare = candidate.removePrefix("@")
                if (bare.lowercase() in RESERVED_INSTAGRAM_PATHS) return null
                if (!INSTAGRAM_REGEX.matches(bare)) return null
                buildSafeUrl(platform, bare)
            }
            SocialPlatform.SNAPCHAT -> {
                val bare = candidate.removePrefix("@").removePrefix("add/").substringBefore('/')
                if (!Regex("^[A-Za-z0-9._\\-]{3,20}$").matches(bare)) return null
                if (bare.lowercase() in setOf("add", "discover", "spotlight", "lens", "login", "support")) return null
                buildSafeUrl(platform, bare)
            }
            SocialPlatform.LINKEDIN -> {
                val cleanPath = candidate.trim('/')
                val (kind, slug) = if (cleanPath.contains('/')) {
                    cleanPath.substringBefore('/').lowercase() to cleanPath.substringAfter('/').substringBefore('/')
                } else {
                    "in" to cleanPath
                }
                if (kind !in RESERVED_LINKEDIN_TYPES) return null
                if (!Regex("^[A-Za-z0-9._\\-%]{2,80}$").matches(slug)) return null
                val url = "https://www.linkedin.com/$kind/$slug/"
                val display = if (kind == "company") "company/$slug" else slug
                if (isSafeProfileUrl(url, platform)) ValidatedProfileTarget(platform, display, url) else null
            }
            SocialPlatform.REDDIT -> {
                val bare = candidate.removePrefix("u/").removePrefix("user/").substringBefore('/')
                if (!Regex("^[A-Za-z0-9_\\-]{3,24}$").matches(bare)) return null
                buildSafeUrl(platform, bare)
            }
            SocialPlatform.TWITCH -> {
                val bare = candidate.removePrefix("@")
                if (bare.lowercase() in RESERVED_TWITCH_PATHS) return null
                if (!Regex("^[A-Za-z0-9_]{3,25}$").matches(bare)) return null
                buildSafeUrl(platform, bare)
            }
            SocialPlatform.TELEGRAM -> {
                val bare = candidate.removePrefix("@")
                if (bare.lowercase() in RESERVED_TELEGRAM_PATHS) return null
                if (!TELEGRAM_REGEX.matches(bare)) return null
                buildSafeUrl(platform, bare)
            }
            SocialPlatform.BLUESKY -> {
                val bare = candidate.removePrefix("@")
                val handle = if (bare.contains('.')) bare else "$bare.bsky.social"
                if (!BLUESKY_REGEX.matches(handle)) return null
                val url = "https://bsky.app/profile/$handle"
                if (isSafeProfileUrl(url, platform)) ValidatedProfileTarget(platform, handle, url) else null
            }
            SocialPlatform.GITHUB -> {
                val bare = candidate.removePrefix("@")
                if (bare.lowercase() in RESERVED_GITHUB_PATHS) return null
                if (!GITHUB_REGEX.matches(bare)) return null
                buildSafeUrl(platform, bare)
            }
            SocialPlatform.PINTEREST -> {
                val bare = candidate.removePrefix("@")
                if (bare.lowercase() in RESERVED_PINTEREST_PATHS) return null
                if (!Regex("^[A-Za-z0-9_]{3,32}$").matches(bare)) return null
                buildSafeUrl(platform, bare)
            }
            SocialPlatform.SPOTIFY -> {
                val cleanPath = candidate.trim('/')
                val (kind, id) = if (cleanPath.contains('/')) {
                    cleanPath.substringBefore('/').lowercase() to cleanPath.substringAfter('/').substringBefore('/')
                } else {
                    "artist" to cleanPath
                }
                if (kind !in setOf("artist", "user")) return null
                if (!SPOTIFY_ID_REGEX.matches(id)) return null
                val url = "https://open.spotify.com/$kind/$id"
                if (isSafeProfileUrl(url, platform)) ValidatedProfileTarget(platform, id, url) else null
            }
            SocialPlatform.IMDB -> {
                val bare = candidate.removePrefix("name/").substringBefore('/').lowercase()
                if (!IMDB_ID_REGEX.matches(bare)) return null
                val url = "https://www.imdb.com/name/$bare/"
                if (isSafeProfileUrl(url, platform)) ValidatedProfileTarget(platform, bare, url) else null
            }
            SocialPlatform.WIKIPEDIA, SocialPlatform.WEBSITE, SocialPlatform.OTHER -> null
        }
    }

    /**
     * Cleans whitespace, leading '@', trailing slashes, and extracts the path handle if a valid
     * matching-platform URL was returned instead of a bare username.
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
            cleaned = extractUsernameFromUrl(UrlSanitizer.clean(cleaned), platform) ?: return null
        }

        cleaned = cleaned
            .substringBefore("#")
            .trim('/')

        // Allow profile.php?id=<digits> for Facebook only
        if (platform == SocialPlatform.FACEBOOK && cleaned.startsWith("profile.php?id=", ignoreCase = true)) {
            val id = cleaned.substringAfter("id=").substringBefore("&")
            return if (FACEBOOK_PROFILE_ID_REGEX.matches(id)) "profile.php?id=$id" else null
        }

        cleaned = cleaned.substringBefore("?").trim()
        // Keep typed prefixes for multi-segment platforms
        cleaned = when (platform) {
            SocialPlatform.YOUTUBE -> {
                if (cleaned.startsWith("channel/", true) ||
                    cleaned.startsWith("c/", true) ||
                    cleaned.startsWith("user/", true)
                ) {
                    cleaned.split('/').take(2).joinToString("/")
                } else {
                    cleaned.removePrefix("@").substringBefore("/")
                }
            }
            SocialPlatform.LINKEDIN -> {
                val p = cleaned.trim('/')
                if (p.startsWith("in/", true) || p.startsWith("company/", true) || p.startsWith("school/", true)) {
                    p.split('/').take(2).joinToString("/")
                } else {
                    p.removePrefix("@").substringBefore("/")
                }
            }
            SocialPlatform.SPOTIFY -> {
                val p = cleaned.trim('/')
                if (p.startsWith("artist/", true) || p.startsWith("user/", true)) {
                    p.split('/').take(2).joinToString("/")
                } else {
                    p.substringBefore("/")
                }
            }
            SocialPlatform.SNAPCHAT -> {
                cleaned.removePrefix("add/").removePrefix("@").substringBefore("/")
            }
            SocialPlatform.REDDIT -> {
                cleaned.removePrefix("user/").removePrefix("u/").removePrefix("@").substringBefore("/")
            }
            SocialPlatform.IMDB -> {
                cleaned.removePrefix("name/").substringBefore("/")
            }
            else -> {
                cleaned.removePrefix("@").substringBefore("/")
            }
        }

        return cleaned.trim().takeIf { it.isNotBlank() }
    }

    /**
     * Extracts a username/path slug from a URL strictly belonging to [platform].
     */
    fun extractUsernameFromUrl(url: String, platform: SocialPlatform): String? {
        return try {
            val uri = URI(UrlSanitizer.clean(url.trim()))
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "https" && scheme != "http") return null
            val host = uri.host?.lowercase() ?: return null
            if (!hostMatchesPlatform(host, platform)) return null

            val segments = (uri.path ?: "").split('/').filter { it.isNotBlank() }
            if (segments.isEmpty()) return null
            val first = segments.first()

            when (platform) {
                SocialPlatform.FACEBOOK -> {
                    if (first.equals("profile.php", ignoreCase = true)) {
                        val idParam = (uri.query ?: "")
                            .split('&')
                            .firstOrNull { it.startsWith("id=") }
                            ?.substringAfter("id=")
                        return if (idParam != null && FACEBOOK_PROFILE_ID_REGEX.matches(idParam)) {
                            "profile.php?id=$idParam"
                        } else null
                    }
                    if (first.equals("people", ignoreCase = true) && segments.size >= 3) {
                        val numeric = segments[2]
                        if (FACEBOOK_PROFILE_ID_REGEX.matches(numeric)) return "profile.php?id=$numeric"
                    }
                    if (first.lowercase() in RESERVED_FACEBOOK_PATHS) return null
                    first
                }
                SocialPlatform.INSTAGRAM -> {
                    if (first.lowercase() in RESERVED_INSTAGRAM_PATHS) return null
                    first
                }
                SocialPlatform.YOUTUBE -> {
                    when {
                        first.startsWith("@") -> first.removePrefix("@")
                        first.equals("channel", true) && segments.size >= 2 -> "channel/${segments[1]}"
                        first.equals("c", true) && segments.size >= 2 -> "c/${segments[1]}"
                        first.equals("user", true) && segments.size >= 2 -> "user/${segments[1]}"
                        first.lowercase() in RESERVED_YOUTUBE_PATHS -> null
                        else -> first
                    }
                }
                SocialPlatform.TIKTOK -> {
                    if (!first.startsWith("@") && first.lowercase() in RESERVED_TIKTOK_PATHS) return null
                    if (segments.size >= 2 && segments[1].equals("video", true)) return first.removePrefix("@")
                    first.removePrefix("@")
                }
                SocialPlatform.X -> {
                    if (first.lowercase() in RESERVED_X_PATHS) return null
                    first.removePrefix("@")
                }
                SocialPlatform.THREADS -> {
                    if (first.startsWith("@")) first.removePrefix("@") else first
                }
                SocialPlatform.SNAPCHAT -> {
                    when {
                        first.equals("add", true) && segments.size >= 2 -> segments[1]
                        first.startsWith("@") -> first.removePrefix("@")
                        else -> first
                    }
                }
                SocialPlatform.LINKEDIN -> {
                    if (first.lowercase() in RESERVED_LINKEDIN_TYPES && segments.size >= 2) {
                        "${first.lowercase()}/${segments[1]}"
                    } else null
                }
                SocialPlatform.REDDIT -> {
                    if ((first.equals("user", true) || first.equals("u", true)) && segments.size >= 2) {
                        segments[1]
                    } else null
                }
                SocialPlatform.TWITCH -> {
                    if (first.lowercase() in RESERVED_TWITCH_PATHS) return null
                    first
                }
                SocialPlatform.TELEGRAM -> {
                    if (first.lowercase() in RESERVED_TELEGRAM_PATHS) return null
                    first
                }
                SocialPlatform.BLUESKY -> {
                    if (first.equals("profile", true) && segments.size >= 2) segments[1] else null
                }
                SocialPlatform.GITHUB -> {
                    if (first.lowercase() in RESERVED_GITHUB_PATHS) return null
                    first
                }
                SocialPlatform.PINTEREST -> {
                    if (first.lowercase() in RESERVED_PINTEREST_PATHS) return null
                    first
                }
                SocialPlatform.SPOTIFY -> {
                    if ((first.equals("artist", true) || first.equals("user", true)) && segments.size >= 2) {
                        "${first.lowercase()}/${segments[1]}"
                    } else null
                }
                SocialPlatform.IMDB -> {
                    if (first.equals("name", true) && segments.size >= 2) segments[1] else null
                }
                SocialPlatform.WIKIPEDIA -> {
                    if (first.equals("wiki", true) && segments.size >= 2) segments.drop(1).joinToString("/") else null
                }
                SocialPlatform.WEBSITE, SocialPlatform.OTHER -> deriveDisplayLabelFromUrl(url)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Detects which [SocialPlatform] (and optional custom label for [SocialPlatform.OTHER]) owns [url].
     */
    fun detectPlatformFromUrl(url: String): Pair<SocialPlatform, String?>? {
        return try {
            val host = URI(url.trim()).host?.lowercase()?.removePrefix("www.") ?: return null
            if (host in SEARCH_ENGINE_HOSTS || host.contains(".google.")) return null

            for (platform in SocialPlatform.entries) {
                if (platform == SocialPlatform.WEBSITE || platform == SocialPlatform.OTHER) continue
                if (hostMatchesPlatform(host, platform)) {
                    return platform to null
                }
            }

            // Well-known global platforms mapped cleanly to OTHER with readable label
            val matchedCustom = CUSTOM_PLATFORM_DOMAIN_NAMES.entries.firstOrNull { (domain, _) ->
                host == domain || host.endsWith(".$domain")
            }
            if (matchedCustom != null) {
                return SocialPlatform.OTHER to matchedCustom.value
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    fun isAnySocialPlatformUrl(url: String): Boolean = detectPlatformFromUrl(url) != null

    /**
     * Verifies a constructed URL has HTTPS scheme, allowed host (or public non-local host for
     * [SocialPlatform.WEBSITE]/[SocialPlatform.OTHER]), and clean path structure.
     */
    fun isSafeProfileUrl(url: String, platform: SocialPlatform): Boolean {
        return try {
            val uri = URI(url)
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase() ?: return false
            if (scheme != "https") return false
            if (!uri.userInfo.isNullOrEmpty()) return false

            if (platform == SocialPlatform.WEBSITE || platform == SocialPlatform.OTHER) {
                if (isUnsafeOrLocalHost(host)) return false
                if (host in SEARCH_ENGINE_HOSTS) return false
                return host.contains('.')
            }
            if (platform == SocialPlatform.WIKIPEDIA) {
                if (!host.endsWith(".wikipedia.org") && host != "wikipedia.org") return false
                val path = uri.path ?: return false
                return path.startsWith("/wiki/") && path.length > 6
            }
            if (!hostMatchesPlatform(host, platform)) return false
            val path = uri.path ?: return false
            path.startsWith("/") && path.length > 1
        } catch (_: Exception) {
            false
        }
    }

    fun isTargetPlatformUrl(url: String, platform: SocialPlatform?): Boolean {
        if (platform == null) return isAnySocialPlatformUrl(url)
        return try {
            val host = URI(url).host?.lowercase() ?: return false
            hostMatchesPlatform(host, platform)
        } catch (_: Exception) {
            false
        }
    }

    private fun hostMatchesPlatform(host: String, platform: SocialPlatform): Boolean {
        val h = host.lowercase()
        return when (platform) {
            SocialPlatform.WIKIPEDIA -> h == "wikipedia.org" || h.endsWith(".wikipedia.org")
            SocialPlatform.WEBSITE, SocialPlatform.OTHER -> false
            SocialPlatform.X -> h in platform.hostnames || h.endsWith(".x.com") || h.endsWith(".twitter.com")
            SocialPlatform.INSTAGRAM -> h in platform.hostnames || h.endsWith(".instagram.com")
            SocialPlatform.FACEBOOK -> h in platform.hostnames || h.endsWith(".facebook.com")
            SocialPlatform.YOUTUBE -> h in platform.hostnames || h.endsWith(".youtube.com")
            SocialPlatform.TIKTOK -> h in platform.hostnames || h.endsWith(".tiktok.com")
            SocialPlatform.THREADS -> h in platform.hostnames || h.endsWith(".threads.net") || h.endsWith(".threads.com")
            SocialPlatform.SNAPCHAT -> h in platform.hostnames || h.endsWith(".snapchat.com")
            SocialPlatform.LINKEDIN -> h in platform.hostnames || h.endsWith(".linkedin.com")
            SocialPlatform.REDDIT -> h in platform.hostnames || h.endsWith(".reddit.com")
            SocialPlatform.TWITCH -> h in platform.hostnames || h.endsWith(".twitch.tv")
            SocialPlatform.TELEGRAM -> h in platform.hostnames
            SocialPlatform.BLUESKY -> h in platform.hostnames
            SocialPlatform.GITHUB -> h in platform.hostnames
            SocialPlatform.PINTEREST -> h in platform.hostnames || h.endsWith(".pinterest.com")
            SocialPlatform.SPOTIFY -> h in platform.hostnames
            SocialPlatform.IMDB -> h in platform.hostnames || h.endsWith(".imdb.com")
        }
    }

    private fun isUnsafeOrLocalHost(host: String): Boolean {
        val h = host.lowercase().trim('[', ']')
        if (h == "localhost" || h.endsWith(".local") || h.endsWith(".localhost")) return true
        if (h == "::1" || h.startsWith("fe80:") || h.startsWith("fc") || h.startsWith("fd")) return true
        val ipv4 = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$").matchEntire(h) ?: return false
        val a = ipv4.groupValues[1].toIntOrNull() ?: return true
        val b = ipv4.groupValues[2].toIntOrNull() ?: return true
        return a == 10 || a == 127 || a == 0 || (a == 192 && b == 168) || (a == 172 && b in 16..31) || (a == 169 && b == 254)
    }

    fun deriveDisplayLabelFromUrl(url: String): String {
        return try {
            val uri = URI(url)
            val host = uri.host?.removePrefix("www.").orEmpty()
            val path = uri.path?.trim('/')?.takeIf { it.isNotBlank() }
            if (path != null && path.length <= 32) "$host/$path" else host
        } catch (_: Exception) {
            url.take(40)
        }
    }

    private fun buildSafeUrl(platform: SocialPlatform, username: String): ValidatedProfileTarget? {
        val url = when (platform) {
            SocialPlatform.INSTAGRAM -> "https://www.instagram.com/$username/"
            SocialPlatform.FACEBOOK -> "https://www.facebook.com/$username/"
            SocialPlatform.YOUTUBE -> "https://www.youtube.com/@$username"
            SocialPlatform.TIKTOK -> "https://www.tiktok.com/@$username"
            SocialPlatform.X -> "https://x.com/$username"
            SocialPlatform.THREADS -> "https://www.threads.net/@$username"
            SocialPlatform.SNAPCHAT -> "https://www.snapchat.com/add/$username"
            SocialPlatform.REDDIT -> "https://www.reddit.com/user/$username/"
            SocialPlatform.TWITCH -> "https://www.twitch.tv/$username"
            SocialPlatform.TELEGRAM -> "https://t.me/$username"
            SocialPlatform.BLUESKY -> "https://bsky.app/profile/$username"
            SocialPlatform.GITHUB -> "https://github.com/$username"
            SocialPlatform.PINTEREST -> "https://www.pinterest.com/$username/"
            else -> return null
        }
        return if (isSafeProfileUrl(url, platform)) {
            ValidatedProfileTarget(platform, username, url)
        } else null
    }
}
