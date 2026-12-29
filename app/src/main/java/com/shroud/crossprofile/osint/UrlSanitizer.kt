package com.shroud.crossprofile.osint

import java.net.URI

/**
 * Strips common tracking query parameters (ClearURLs-inspired) from discovered social & web URLs
 * while strictly preserving essential identifiers such as Facebook `profile.php?id=<digits>`.
 */
object UrlSanitizer {

    private val TRACKING_EXACT_KEYS = setOf(
        "fbclid", "igshid", "igsh", "mibextid", "si", "ref", "ref_src", "ref_url",
        "feature", "pp", "s", "t", "trk", "context", "source", "from", "spm",
        "gclid", "dclid", "msclkid", "mc_cid", "mc_eid", "yclid", "_ga", "_gl",
        "fb_action_ids", "fb_action_types", "fb_source", "notif_id", "notif_t",
        "__tn__", "paipv", "eav", "rdid", "share_url", "is_from_webapp", "sender_device"
    )

    private val TRACKING_PREFIXES = listOf("utm_", "ga_", "fb_", "ig_", "tt_")

    fun clean(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return trimmed
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return trimmed
            if (scheme != "https" && scheme != "http") return trimmed
            val query = uri.rawQuery
            val cleanQuery = if (query.isNullOrBlank()) {
                null
            } else {
                val host = uri.host?.lowercase().orEmpty()
                val path = uri.path?.lowercase().orEmpty()
                val isFbProfilePhp = host.contains("facebook.com") && path.contains("profile.php")
                val kept = query.split('&').filter { pair ->
                    if (pair.isBlank()) return@filter false
                    val key = pair.substringBefore('=').lowercase()
                    if (isFbProfilePhp && key == "id") return@filter true
                    if (key in TRACKING_EXACT_KEYS) return@filter false
                    TRACKING_PREFIXES.none { key.startsWith(it) }
                }
                kept.takeIf { it.isNotEmpty() }?.joinToString("&")
            }

            // Reconstruct without fragment (keeps clean profile links)
            val portPart = if (uri.port != -1 &&
                !((scheme == "https" && uri.port == 443) || (scheme == "http" && uri.port == 80))
            ) ":${uri.port}" else ""
            val authPart = uri.rawAuthority?.takeIf { it.isNotBlank() } ?: "${uri.host}$portPart"
            val pathPart = uri.rawPath.orEmpty()
            val queryPart = if (cleanQuery != null) "?$cleanQuery" else ""
            "$scheme://$authPart$pathPart$queryPart"
        } catch (_: Exception) {
            trimmed
        }
    }
}
