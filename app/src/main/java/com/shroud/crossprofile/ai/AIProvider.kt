package com.shroud.crossprofile.ai

import com.shroud.crossprofile.core.model.AIProviderType
import com.shroud.crossprofile.core.model.GlobalProfileIdentificationResult
import com.shroud.crossprofile.core.model.MultiProfileExtractionResult
import com.shroud.crossprofile.core.model.ProfileExtractionResult
import com.shroud.crossprofile.core.model.ProfileIdentificationResult
import com.shroud.crossprofile.core.model.ProviderTestResult
import com.shroud.crossprofile.core.model.SearchResultCollection
import com.shroud.crossprofile.core.model.SocialPlatform

/**
 * Common interface implemented independently by GeminiProvider and DeepSeekProvider.
 * Both stages of an identification run MUST execute on the same selected provider instance.
 */
interface AIProvider {
    val type: AIProviderType
    val modelId: String
    val supportsVision: Boolean

    suspend fun extractProfileFromImage(
        image: ByteArray,
        sourcePlatform: SocialPlatform
    ): ProfileExtractionResult

    /**
     * Multi-Detection mode: extracts ALL visible text names AND recognized famous celebrities
     * present in the screenshot in a single vision call.
     */
    suspend fun extractProfilesFromImage(
        image: ByteArray,
        sourcePlatform: SocialPlatform
    ): MultiProfileExtractionResult

    suspend fun identifyDestinationUsername(
        personName: String,
        sourcePlatform: SocialPlatform,
        destinationPlatform: SocialPlatform,
        scrapedSearchResults: SearchResultCollection
    ): ProfileIdentificationResult

    /**
     * Global fallback second stage: analyzes scraped Google/Brave Search results using a true
     * system prompt to extract ALL verified social handles across ALL platforms worldwide.
     */
    suspend fun identifyAllSocialProfiles(
        personName: String,
        sourcePlatform: SocialPlatform?,
        scrapedSearchResults: SearchResultCollection
    ): GlobalProfileIdentificationResult

    suspend fun testConnection(probeImage: ByteArray): ProviderTestResult
}
