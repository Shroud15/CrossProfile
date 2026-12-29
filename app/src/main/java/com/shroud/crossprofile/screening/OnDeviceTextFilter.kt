package com.shroud.crossprofile.screening

/**
 * Strips short UI noise (single chars, timestamps, battery %, follower stats, URLs, and
 * common app/brand chrome) before feeding OCR output into the multilingual NER model.
 * Preserves Unicode letters across all scripts (`\p{L}`).
 */
object OnDeviceTextFilter {

    private val UI_NOISE_WORDS = setOf(
        "like", "likes", "comment", "comments", "share", "shares", "follow", "following", "followers",
        "message", "call", "email", "more", "home", "reels", "reel", "watch", "search", "menu",
        "settings", "notifications", "profile", "posts", "post", "edit", "save", "saved", "reply",
        "replies", "send", "view", "hide", "report", "block", "sponsored", "advertisement", "ad",
        "instagram", "facebook", "meta", "youtube", "tiktok", "twitter", "whatsapp", "telegram",
        "chrome", "brave", "android", "wifi", "lte", "5g", "4g", "back", "next", "done", "cancel",
        "today", "yesterday", "ago", "now", "live", "story", "stories", "highlights", "tagged",
        "photos", "videos", "about", "friends", "mutual", "verified", "official", "bio", "link"
    )

    private val TIMESTAMP_REGEX = Regex("\\b\\d{1,2}:\\d{2}(?:\\s?[ap]m)?\\b", RegexOption.IGNORE_CASE)
    private val PERCENT_REGEX = Regex("\\b\\d{1,3}%\\b")
    private val COUNT_REGEX = Regex("\\b\\d+(?:[.,]\\d+)?[kKmMbB+]?\\b")
    private val URL_REGEX = Regex("https?://\\S+|www\\.\\S+", RegexOption.IGNORE_CASE)
    private val HAS_LETTER_REGEX = Regex("[\\p{L}\\p{M}]{2,}")

    fun cleanOcrLines(rawLines: List<String>): String {
        val cleaned = mutableListOf<String>()
        val seen = mutableSetOf<String>()

        for (raw in rawLines) {
            var line = raw
                .replace(URL_REGEX, " ")
                .replace(TIMESTAMP_REGEX, " ")
                .replace(PERCENT_REGEX, " ")
                .replace(Regex("[|\\[\\]{}()<>•·_]+"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            // Remove standalone numbers/counts (e.g. "12.4K", "403")
            val words = line.split(' ').filter { token ->
                val t = token.trim(',', '.', ';', ':', '!', '?', '"', '\'', '-', '—')
                if (t.length <= 1) return@filter false
                if (COUNT_REGEX.matches(t)) return@filter false
                if (t.lowercase() in UI_NOISE_WORDS) return@filter false
                HAS_LETTER_REGEX.containsMatchIn(t)
            }

            if (words.isEmpty()) continue
            val finalLine = words.joinToString(" ").trim()
            if (finalLine.length < 2) continue
            val norm = finalLine.lowercase()
            if (seen.add(norm)) {
                cleaned.add(finalLine)
            }
        }
        return cleaned.joinToString("\n")
    }
}
