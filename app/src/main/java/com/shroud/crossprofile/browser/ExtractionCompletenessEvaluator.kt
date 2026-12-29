package com.shroud.crossprofile.browser

import com.shroud.crossprofile.core.model.ExtractionLevel
import com.shroud.crossprofile.core.model.SearchResultItem

/**
 * Evaluates whether the full-page Brave Search HTML/DOM scrape is complete.
 * Scrolling is intentionally disabled: if structured data is missing or empty,
 * a single rendered screenshot fallback is taken without scrolling down.
 */
object ExtractionCompletenessEvaluator {

    data class CompletenessReport(
        val isComplete: Boolean,
        val shouldCaptureScreenshot: Boolean,
        val reason: String?
    )

    fun evaluate(
        rawHtmlResultCount: Int,
        renderedResults: List<SearchResultItem>,
        visibleTextLength: Int,
        captchaDetected: Boolean
    ): CompletenessReport {
        if (captchaDetected) {
            return CompletenessReport(
                isComplete = false,
                shouldCaptureScreenshot = false,
                reason = "Brave Search requested human verification (CAPTCHA)."
            )
        }

        val withTitle = renderedResults.count { it.title.isNotBlank() }
        val withUrl = renderedResults.count { it.url.isNotBlank() }
        val withSnippet = renderedResults.count { it.snippet.length >= 20 }
        val socialMatches = renderedResults.count { it.isSocialMatch }

        if (renderedResults.isEmpty()) {
            val reason = if (visibleTextLength > 200) {
                "Page rendered $visibleTextLength chars of text, but structured HTML/DOM extraction found 0 results."
            } else {
                "No search results extracted from HTML or rendered DOM."
            }
            return CompletenessReport(
                isComplete = false,
                shouldCaptureScreenshot = visibleTextLength > 60,
                reason = reason
            )
        }

        if (withTitle < renderedResults.size || withUrl < renderedResults.size) {
            return CompletenessReport(
                isComplete = false,
                shouldCaptureScreenshot = true,
                reason = "Extracted results are missing titles or destination URLs."
            )
        }

        if (renderedResults.size >= 3 && withSnippet == 0) {
            return CompletenessReport(
                isComplete = false,
                shouldCaptureScreenshot = true,
                reason = "Result snippets/descriptions were missing from DOM extraction."
            )
        }

        if (socialMatches == 0 && renderedResults.size < 3 && visibleTextLength < 500) {
            return CompletenessReport(
                isComplete = false,
                shouldCaptureScreenshot = true,
                reason = "Very sparse results (${renderedResults.size}); attaching single rendered screenshot fallback."
            )
        }

        val reason = if (renderedResults.size > rawHtmlResultCount && rawHtmlResultCount == 0) {
            "Raw HTML contained 0 results; rendered DOM extraction recovered ${renderedResults.size} results."
        } else null

        return CompletenessReport(
            isComplete = true,
            shouldCaptureScreenshot = false,
            reason = reason
        )
    }

    fun selectHighestLevel(
        rawHtmlCount: Int,
        domCount: Int,
        visibleTextLength: Int,
        screenshotsCaptured: Int
    ): ExtractionLevel = when {
        screenshotsCaptured >= 1 -> ExtractionLevel.LEVEL_4_VIEWPORT_SCREENSHOT
        domCount > 0 && domCount >= rawHtmlCount -> ExtractionLevel.LEVEL_2_RENDERED_DOM
        rawHtmlCount > 0 -> ExtractionLevel.LEVEL_1_RAW_HTML
        visibleTextLength >= 120 -> ExtractionLevel.LEVEL_3_RENDERED_TEXT
        else -> ExtractionLevel.LEVEL_6_BLOCKED_OR_FAILED
    }
}
