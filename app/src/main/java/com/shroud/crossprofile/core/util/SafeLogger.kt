package com.shroud.crossprofile.core.util

import android.util.Log

/**
 * Logger wrapper that redacts API keys and bearer tokens so secrets never appear in logcat.
 */
object SafeLogger {

    private const val PREFIX = "CrossProfile/"

    private val SECRET_PATTERNS = listOf(
        Regex("(AIza[0-9A-Za-z_\\-]{20,})"),
        Regex("(sk-[0-9A-Za-z_\\-]{16,})"),
        Regex("(Bearer\\s+)[A-Za-z0-9._\\-]{12,}", RegexOption.IGNORE_CASE),
        Regex("([?&]key=)[^&\\s]+", RegexOption.IGNORE_CASE),
        Regex("(x-goog-api-key[:=]\\s*)[^\\s,;]+", RegexOption.IGNORE_CASE)
    )

    fun d(tag: String, message: String) {
        runCatching { Log.d(PREFIX + tag, redact(message)) }
    }

    fun i(tag: String, message: String) {
        runCatching { Log.i(PREFIX + tag, redact(message)) }
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        runCatching {
            if (throwable != null) {
                Log.w(PREFIX + tag, redact(message), throwable)
            } else {
                Log.w(PREFIX + tag, redact(message))
            }
        }
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        runCatching {
            if (throwable != null) {
                Log.e(PREFIX + tag, redact(message), throwable)
            } else {
                Log.e(PREFIX + tag, redact(message))
            }
        }
    }

    fun redact(text: String): String {
        var result = text
        SECRET_PATTERNS.forEach { pattern ->
            result = pattern.replace(result) { match ->
                if (match.groups.size > 1 && match.groups[1] != null) {
                    val g1 = match.groups[1]!!.value
                    if (g1.startsWith("AIza") || g1.startsWith("sk-")) "[REDACTED]" else "${g1}[REDACTED]"
                } else {
                    "[REDACTED]"
                }
            }
        }
        return result
    }
}
