package com.shroud.crossprofile

import com.shroud.crossprofile.ai.GeminiProvider
import com.shroud.crossprofile.ai.JsonExtractionParser
import com.shroud.crossprofile.ai.ModelCatalog
import com.shroud.crossprofile.browser.BraveHtmlScraper
import com.shroud.crossprofile.browser.BravePageClassifier
import com.shroud.crossprofile.browser.ExtractionCompletenessEvaluator
import com.shroud.crossprofile.core.model.AIProviderType
import com.shroud.crossprofile.core.model.ExtractionLevel
import com.shroud.crossprofile.core.model.SearchResultItem
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.util.SafeLogger
import com.shroud.crossprofile.core.util.SearchQueryBuilder
import com.shroud.crossprofile.core.util.UsernameValidator
import com.shroud.crossprofile.screening.OnDeviceTextFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossProfileUnitTest {

    // --- UsernameValidator ---

    @Test
    fun instagram_validHandles_and_urlConstruction() {
        val a = UsernameValidator.validateAndBuild("example.celebrity_1", SocialPlatform.INSTAGRAM)
        assertNotNull(a)
        assertEquals("example.celebrity_1", a?.username)
        assertEquals("https://www.instagram.com/example.celebrity_1/", a?.canonicalUrl)

        val b = UsernameValidator.validateAndBuild("@examplecelebrity", SocialPlatform.INSTAGRAM)
        assertEquals("examplecelebrity", b?.username)

        val c = UsernameValidator.validateAndBuild(
            "https://www.instagram.com/examplecelebrity/?hl=en",
            SocialPlatform.INSTAGRAM
        )
        assertEquals("examplecelebrity", c?.username)
    }

    @Test
    fun instagram_rejectsReservedAndUnsafe() {
        assertNull(UsernameValidator.validateAndBuild("explore", SocialPlatform.INSTAGRAM))
        assertNull(UsernameValidator.validateAndBuild("reel", SocialPlatform.INSTAGRAM))
        assertNull(UsernameValidator.validateAndBuild("bad..name", SocialPlatform.INSTAGRAM))
        assertNull(UsernameValidator.validateAndBuild("https://evil.example/user", SocialPlatform.INSTAGRAM))
        assertNull(UsernameValidator.validateAndBuild("javascript:alert(1)", SocialPlatform.INSTAGRAM))
        assertNull(UsernameValidator.validateAndBuild("null", SocialPlatform.INSTAGRAM))
    }

    @Test
    fun facebook_validHandles_and_numericProfileId() {
        val a = UsernameValidator.validateAndBuild("ExampleCelebrity", SocialPlatform.FACEBOOK)
        assertEquals("https://www.facebook.com/ExampleCelebrity/", a?.canonicalUrl)

        val b = UsernameValidator.validateAndBuild(
            "https://www.facebook.com/profile.php?id=10001234567890",
            SocialPlatform.FACEBOOK
        )
        assertNotNull(b)
        assertEquals("profile.php?id=10001234567890", b?.username)
        assertEquals("https://www.facebook.com/profile.php?id=10001234567890", b?.canonicalUrl)

        val c = UsernameValidator.validateAndBuild(
            "https://www.facebook.com/people/John-Doe/10009998887776/",
            SocialPlatform.FACEBOOK
        )
        assertEquals("profile.php?id=10009998887776", c?.username)
    }

    @Test
    fun facebook_rejectsReservedPaths() {
        assertNull(UsernameValidator.validateAndBuild("groups", SocialPlatform.FACEBOOK))
        assertNull(UsernameValidator.validateAndBuild("login", SocialPlatform.FACEBOOK))
        assertNull(UsernameValidator.validateAndBuild("marketplace", SocialPlatform.FACEBOOK))
        assertNull(UsernameValidator.validateAndBuild("https://instagram.com/someone", SocialPlatform.FACEBOOK))
    }

    // --- SearchQueryBuilder ---

    @Test
    fun searchQueryBuilder_usesRealBraveWebSearch() {
        val qFbToIg = SearchQueryBuilder.buildQuery("Example Celebrity", SocialPlatform.FACEBOOK)
        assertEquals("Example Celebrity Instagram official profile", qFbToIg)

        val qIgToFb = SearchQueryBuilder.buildQuery("Example Celebrity", SocialPlatform.INSTAGRAM)
        assertEquals("Example Celebrity Facebook official profile", qIgToFb)

        val url = SearchQueryBuilder.buildBraveSearchUrl(qFbToIg)
        assertTrue(url.startsWith("https://search.brave.com/search?q="))
        assertFalse(url.contains("api.search.brave.com"))
    }

    // --- JsonExtractionParser ---

    @Test
    fun jsonParser_stage1_stripsFences() {
        val raw = """
            ```json
            {
              "person_name": "Example Celebrity",
              "source_platform": "INSTAGRAM",
              "visible_username": "@examplecelebrity",
              "confidence": 0.99
            }
            ```
        """.trimIndent()
        val parsed = JsonExtractionParser.parseFirstStage(raw, SocialPlatform.INSTAGRAM, "gemini-3.8-flash")
        assertEquals("Example Celebrity", parsed.personName)
        assertEquals(SocialPlatform.INSTAGRAM, parsed.sourcePlatform)
        assertEquals("examplecelebrity", parsed.visibleUsername)
        assertTrue(parsed.isUsable)
    }

    @Test
    fun jsonParser_stage2_handlesUncertainSafely() {
        val raw = """
            {
              "person_name": "Alex Smith",
              "source_platform": "FACEBOOK",
              "destination_platform": "INSTAGRAM",
              "destination_username": "alexsmith_fan",
              "confidence": 0.42,
              "uncertain": true,
              "reason": "Only fan accounts appeared in results."
            }
        """.trimIndent()
        val parsed = JsonExtractionParser.parseSecondStage(
            rawText = raw,
            personName = "Alex Smith",
            sourcePlatform = SocialPlatform.FACEBOOK,
            destinationPlatform = SocialPlatform.INSTAGRAM,
            modelUsed = "deepseek-flash"
        )
        assertTrue(parsed.isUncertain)
        assertNull(parsed.destinationUsername)
        assertFalse(parsed.hasCandidate)
    }

    // --- BraveHtmlScraper ---

    @Test
    fun braveHtmlScraper_extractsWebResults() {
        val html = """
            <html>
            <head><title>Example Celebrity Instagram - Brave Search</title></head>
            <body>
              <div class="snippet" data-type="web">
                <a href="https://www.instagram.com/examplecelebrity/">
                  <div class="title">Example Celebrity (@examplecelebrity) • Instagram</div>
                </a>
                <p class="snippet-description">12M Followers, Official Instagram account of Example Celebrity.</p>
              </div>
              <div class="snippet" data-type="web">
                <a href="https://en.wikipedia.org/wiki/Example_Celebrity">
                  <div class="title">Example Celebrity - Wikipedia</div>
                </a>
                <p class="snippet-description">Biography and links for Example Celebrity.</p>
              </div>
              <div class="snippet" data-type="web">
                <a href="https://search.brave.com/internal">
                  <div class="title">Brave Internal</div>
                </a>
              </div>
            </body>
            </html>
        """.trimIndent()

        val parsed = BraveHtmlScraper.parse(html, SocialPlatform.INSTAGRAM)
        assertFalse(parsed.looksLikeCaptcha)
        assertEquals(2, parsed.results.size)
        assertTrue(parsed.results[0].isSocialMatch)
        assertEquals("https://www.instagram.com/examplecelebrity/", parsed.results[0].url)
        assertTrue(parsed.results[0].snippet.contains("Official Instagram"))
    }

    @Test
    fun braveHtmlScraper_detectsCaptchaPage() {
        val html = """{"type":"success","location":"/captcha/slider","data":"sliderChallenge"}"""
        val parsed = BraveHtmlScraper.parse(html, SocialPlatform.INSTAGRAM)
        assertTrue(parsed.looksLikeCaptcha)
    }

    // --- ExtractionCompletenessEvaluator ---

    @Test
    fun completenessEvaluator_triggersSingleScreenshotWhenDomEmptyNoScroll() {
        val report = ExtractionCompletenessEvaluator.evaluate(
            rawHtmlResultCount = 0,
            renderedResults = emptyList(),
            visibleTextLength = 1500,
            captchaDetected = false
        )
        assertFalse(report.isComplete)
        assertTrue(report.shouldCaptureScreenshot)
    }

    @Test
    fun completenessEvaluator_selectsCorrectHighestLevel() {
        assertEquals(
            ExtractionLevel.LEVEL_4_VIEWPORT_SCREENSHOT,
            ExtractionCompletenessEvaluator.selectHighestLevel(0, 0, 500, 1)
        )
        assertEquals(
            ExtractionLevel.LEVEL_2_RENDERED_DOM,
            ExtractionCompletenessEvaluator.selectHighestLevel(0, 6, 900, 0)
        )
        assertEquals(
            ExtractionLevel.LEVEL_1_RAW_HTML,
            ExtractionCompletenessEvaluator.selectHighestLevel(5, 3, 900, 0)
        )
    }

    @Test
    fun pageClassifier_blocksBotDetectionAndRequiresRealSearchResults() {
        assertTrue(BravePageClassifier.isCaptchaUrl("https://search.brave.com/captcha/slider?q=test"))
        assertFalse(BravePageClassifier.isSearchResultsUrl("https://search.brave.com/captcha/slider?q=test"))
        assertFalse(BravePageClassifier.isSearchResultsUrl("https://search.brave.com/"))
        assertTrue(BravePageClassifier.isSearchResultsUrl("https://search.brave.com/search?q=Taylor+Swift+Instagram&source=web"))

        assertNotNull(
            BravePageClassifier.detectCaptchaReason(
                url = "https://search.brave.com/search?q=test",
                pageTitle = "Just a moment...",
                textExcerpt = "Please wait while we verify you are human."
            )
        )
        assertFalse(
            BravePageClassifier.isReadyToScrapeResults(
                url = "https://search.brave.com/search?q=test",
                captchaDetected = true,
                genuineResultCount = 5,
                hasResultsContainer = true,
                visibleTextLength = 2000
            )
        )
        assertFalse(
            BravePageClassifier.isReadyToScrapeResults(
                url = "https://search.brave.com/search?q=test",
                captchaDetected = false,
                genuineResultCount = 0,
                hasResultsContainer = false,
                visibleTextLength = 350
            )
        )
        assertTrue(
            BravePageClassifier.isReadyToScrapeResults(
                url = "https://search.brave.com/search?q=test",
                captchaDetected = false,
                genuineResultCount = 4,
                hasResultsContainer = true,
                visibleTextLength = 1200
            )
        )
    }

    @Test
    fun geminiProvider_filtersThoughtPartsFromJsonResponse() {
        val provider = GeminiProvider(apiKey = "dummy", modelId = "gemini-3.8-flash")
        val raw = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "thought": true, "text": "Let me read the profile name carefully..." },
                      { "text": "{\"person_name\":\"Example Celebrity\",\"source_platform\":\"FACEBOOK\",\"confidence\":0.97}" }
                    ]
                  },
                  "finishReason": "STOP"
                }
              ]
            }
        """.trimIndent()
        val extracted = provider.extractCandidateText(raw)
        assertFalse(extracted.contains("Let me read"))
        val parsed = JsonExtractionParser.parseFirstStage(extracted, SocialPlatform.FACEBOOK, "gemini-3.8-flash")
        assertEquals("Example Celebrity", parsed.personName)
        assertEquals(0.97, parsed.confidence, 0.001)
    }

    // --- ModelCatalog honesty ---

    @Test
    fun deepSeekCatalog_honestlyDistinguishesVisionSupport() {
        assertTrue(ModelCatalog.isVisionSupported(AIProviderType.DEEPSEEK, "deepseek-flash"))
        assertTrue(ModelCatalog.isVisionSupported(AIProviderType.DEEPSEEK, "deepseek-v4-flash-vision-exp"))
        assertFalse(ModelCatalog.isVisionSupported(AIProviderType.DEEPSEEK, "deepseek-v4-pro"))
        assertFalse(ModelCatalog.isVisionSupported(AIProviderType.DEEPSEEK, "deepseek-chat"))
    }

    // --- SafeLogger redaction ---

    @Test
    fun multiDetectionParser_deduplicatesNamesAndCelebrities() {
        val raw = """
            {
              "source_platform": "INSTAGRAM",
              "people": [
                { "person_name": "Zendaya", "visible_username": "zendaya", "source_hint": "recognized celebrity photo", "confidence": 0.96 },
                { "person_name": "zendaya", "visible_username": null, "source_hint": "mention", "confidence": 0.80 },
                { "person_name": "Tom Holland", "visible_username": null, "source_hint": "recognized celebrity photo", "confidence": 0.92 }
              ]
            }
        """.trimIndent()
        val parsed = JsonExtractionParser.parseFirstStageMulti(raw, SocialPlatform.INSTAGRAM, "gemini-3.5-flash-lite")
        assertEquals(2, parsed.people.size)
        assertEquals("Zendaya", parsed.people[0].personName)
        assertEquals("Tom Holland", parsed.people[1].personName)
    }

    @Test
    fun onDeviceTextFilter_stripsUiNoiseAndPreservesMultilingualNames() {
        val cleaned = OnDeviceTextFilter.cleanOcrLines(
            listOf(
                "12:45 87% 5G",
                "Follow Following 12.4K Likes",
                "Shah Rukh Khan",
                "शाहरुख खान",
                "https://instagram.com/test",
                "A"
            )
        )
        assertFalse(cleaned.contains("12:45"))
        assertFalse(cleaned.contains("87%"))
        assertFalse(cleaned.contains("Follow"))
        assertTrue(cleaned.contains("Shah Rukh Khan"))
        assertTrue(cleaned.contains("शाहरुख खान"))
    }

    @Test
    fun jsonParser_stage2_returnsAllCandidatesWithSingleHighConfidenceMatch() {
        val raw = """
            {
              "person_name": "Example Celebrity",
              "source_platform": "FACEBOOK",
              "destination_platform": "INSTAGRAM",
              "destination_username": "examplecelebrity",
              "confidence": 0.96,
              "uncertain": false,
              "reason": "Official verified Instagram account.",
              "candidates": [
                { "username": "example_alt", "confidence": 0.62, "is_high_confidence": false, "reason": "Possible alt" },
                { "username": "examplecelebrity", "confidence": 0.96, "is_high_confidence": true, "reason": "Official verified" },
                { "username": "EXAMPLECELEBRITY", "confidence": 0.80, "is_high_confidence": false, "reason": "Duplicate" }
              ]
            }
        """.trimIndent()
        val parsed = JsonExtractionParser.parseSecondStage(
            rawText = raw,
            personName = "Example Celebrity",
            sourcePlatform = SocialPlatform.FACEBOOK,
            destinationPlatform = SocialPlatform.INSTAGRAM,
            modelUsed = "gemini-3.5-flash-lite"
        )
        assertFalse(parsed.isUncertain)
        assertEquals("examplecelebrity", parsed.destinationUsername)
        assertEquals(2, parsed.candidates.size)
        assertEquals("examplecelebrity", parsed.candidates[0].username)
        assertTrue(parsed.candidates[0].isHighConfidence)
        assertEquals("example_alt", parsed.candidates[1].username)
        assertFalse(parsed.candidates[1].isHighConfidence)
    }

    @Test
    fun supplementalSocialCandidates_recoversInstagramHandlesAndSkipsReserved() {
        val ai = JsonExtractionParser.parseSecondStage(
            rawText = """
                {
                  "person_name": "Example Celebrity",
                  "source_platform": "FACEBOOK",
                  "destination_platform": "INSTAGRAM",
                  "destination_username": "official_handle",
                  "confidence": 0.95,
                  "uncertain": false,
                  "candidates": [
                    { "username": "official_handle", "confidence": 0.95, "is_high_confidence": true, "reason": "Verified" }
                  ]
                }
            """.trimIndent(),
            personName = "Example Celebrity",
            sourcePlatform = SocialPlatform.FACEBOOK,
            destinationPlatform = SocialPlatform.INSTAGRAM,
            modelUsed = "gemini-3.5-flash-lite"
        )
        val collection = com.shroud.crossprofile.core.model.SearchResultCollection(
            query = "Example Celebrity Instagram official profile",
            searchUrl = "https://search.brave.com/search?q=test",
            destinationPlatform = SocialPlatform.INSTAGRAM,
            results = listOf(
                SearchResultItem(1, "Official", "https://www.instagram.com/official_handle/", "", isSocialMatch = true),
                SearchResultItem(2, "Alt", "https://www.instagram.com/second_handle/", "", isSocialMatch = true),
                SearchResultItem(3, "Reel", "https://www.instagram.com/reel/abc123/", "", isSocialMatch = true)
            ),
            renderedPageText = "",
            diagnostics = com.shroud.crossprofile.core.model.ExtractionDiagnostics(
                searchUrl = "https://search.brave.com/search?q=test",
                query = "test"
            )
        )
        val merged = JsonExtractionParser.mergeWithSupplementalCandidates(ai, collection, SocialPlatform.INSTAGRAM)
        assertEquals(2, merged.size)
        assertEquals("official_handle", merged[0].username)
        assertTrue(merged[0].isHighConfidence)
        assertEquals("second_handle", merged[1].username)
        assertFalse(merged[1].isHighConfidence)
    }

    @Test
    fun searchQueryBuilder_supportsBraveAndGoogleSearchUrls() {
        val braveUrl = SearchQueryBuilder.buildSearchUrl("Example Celebrity Instagram", com.shroud.crossprofile.core.model.SearchEngine.BRAVE)
        assertTrue(braveUrl.startsWith("https://search.brave.com/search?q="))

        val googleUrl = SearchQueryBuilder.buildSearchUrl("Example Celebrity Instagram", com.shroud.crossprofile.core.model.SearchEngine.GOOGLE)
        assertTrue(googleUrl.startsWith("https://www.google.com/search?q="))
        assertFalse(googleUrl.contains("customsearch"))
    }

    @Test
    fun googlePageClassifier_unwrapsRedirectsAndDetectsSorryConsent() {
        val unwrapped = BravePageClassifier.unwrapGoogleRedirectUrl(
            "/url?q=https%3A%2F%2Fwww.instagram.com%2Fexamplecelebrity%2F&sa=U&ved=2ahUKE"
        )
        assertEquals("https://www.instagram.com/examplecelebrity/", unwrapped)

        assertTrue(BravePageClassifier.isCaptchaUrl("https://www.google.com/sorry/index?continue=https://www.google.com/search"))
        assertTrue(BravePageClassifier.isCaptchaUrl("https://consent.google.com/m?continue=https://www.google.com/search"))
        assertTrue(BravePageClassifier.isSearchResultsUrl("https://www.google.com/search?q=Example+Celebrity+Instagram&hl=en"))
        assertFalse(BravePageClassifier.isSearchResultsUrl("https://www.google.com/sorry/index?q=test"))
    }

    @Test
    fun googleHtmlScraper_unwrapsRedirectsAndDecodesEscapedHydrationScripts() {
        val html = """
            <html>
            <head><title>Example Celebrity Instagram - Google Search</title></head>
            <body>
              <div id="rso">
                <div class="MjjYud">
                  <div class="g">
                    <a href="/url?q=https%3A%2F%2Fwww.instagram.com%2Fexamplecelebrity%2F&sa=U">
                      <h3>Example Celebrity (@examplecelebrity) • Instagram photos</h3>
                    </a>
                    <div class="VwiC3b">12M Followers, Official Instagram account.</div>
                  </div>
                </div>
              </div>
              <script>
                window.AF_initDataCallback({data:"https:\/\/www.instagram.com\/hidden_alt_handle\/ and https%3A%2F%2Fwww.instagram.com%2Fencoded_handle%2F"});
              </script>
            </body>
            </html>
        """.trimIndent()
        val parsed = BraveHtmlScraper.parse(
            html = html,
            destinationPlatform = SocialPlatform.INSTAGRAM,
            searchEngine = com.shroud.crossprofile.core.model.SearchEngine.GOOGLE
        )
        assertFalse(parsed.looksLikeCaptcha)
        val urls = parsed.results.map { it.url }
        assertTrue(urls.any { it.contains("instagram.com/examplecelebrity") })
        assertTrue(urls.any { it.contains("instagram.com/hidden_alt_handle") })
        assertTrue(urls.any { it.contains("instagram.com/encoded_handle") })
    }

    @Test
    fun googleHtmlScraper_doesNotFalsePositiveCaptchaOnInlineScripts() {
        val html = """
            <html>
            <head><title>Iswarya Menon Facebook official profile - Google Search</title></head>
            <body>
              <script>
                window.googleConfig = { sorryUrl: "/sorry/index", recaptcha: "www.google.com/recaptcha/api.js", msg: "before you continue to google" };
              </script>
              <div id="rso">
                <div class="mnr-c">
                  <a data-rw="/url?q=https%3A%2F%2Fwww.facebook.com%2FIswaryamenonofficial%2F&sa=U" href="/url?q=https%3A%2F%2Fwww.facebook.com%2FIswaryamenonofficial%2F&sa=U">
                    <div role="heading">Iswarya Menon (@Iswaryamenonofficial)</div>
                  </a>
                  <p>4.9M followers · This is my official page.</p>
                </div>
              </div>
            </body>
            </html>
        """.trimIndent()
        val parsed = BraveHtmlScraper.parse(
            html = html,
            destinationPlatform = SocialPlatform.FACEBOOK,
            searchEngine = com.shroud.crossprofile.core.model.SearchEngine.GOOGLE
        )
        assertFalse(parsed.looksLikeCaptcha)
        assertTrue(parsed.results.any { it.url.contains("facebook.com/Iswaryamenonofficial") })
    }

    @Test
    fun googleHtmlScraper_extractsModernGotoOrganicCardsAndSynthesizesSocialUrls() {
        val html = """
            <html>
            <head><title>Taylor Swift Instagram - Google Search</title></head>
            <body>
              <div id="rso">
                <div class="MjjYud" data-hveid="CARD1">
                  <div data-snf="dqs64d">Instagram&#160;&#183;&#160;taylorswift</div>
                  <div data-snf="X87mVe">282M+ followers</div>
                  <a href="/goto?url=CAES_ENCRYPTED_TOKEN_1">
                    <div role="heading" data-snf="GuLy6c">Taylor Swift (@taylorswift) • Instagram photos and videos</div>
                  </a>
                  <div data-snf="nke7rc">Official Instagram account of Taylor Swift.</div>
                </div>
                <div class="MjjYud" data-hveid="CARD2">
                  <div data-snf="dqs64d">Instagram&#160;&#183;&#160;taylornation</div>
                  <a href="/goto?url=CAES_ENCRYPTED_TOKEN_2">
                    <div role="heading">Taylor Nation</div>
                  </a>
                  <div data-snf="nke7rc">Official management account.</div>
                </div>
                <a href="/goto?url=CAES_CITATION_3" aria-label="Instagram&#160;&#183;&#160;tswift_verified">Citation</a>
              </div>
            </body>
            </html>
        """.trimIndent()
        val parsed = BraveHtmlScraper.parse(
            html = html,
            destinationPlatform = SocialPlatform.INSTAGRAM,
            searchEngine = com.shroud.crossprofile.core.model.SearchEngine.GOOGLE
        )
        assertFalse(parsed.looksLikeCaptcha)
        val urls = parsed.results.map { it.url }
        assertTrue(urls.any { it.equals("https://www.instagram.com/taylorswift/", ignoreCase = true) })
        assertTrue(urls.any { it.equals("https://www.instagram.com/taylornation/", ignoreCase = true) })
        assertTrue(urls.any { it.equals("https://www.instagram.com/tswift_verified/", ignoreCase = true) })
    }

    @Test
    fun googlePageClassifier_detectsSearchGuardStubAndSynthesizesHandles() {
        assertTrue(BravePageClassifier.isGoogleOrganicGotoUrl("/goto?url=CAESabcd1234"))
        assertTrue(
            BravePageClassifier.isGoogleSearchGuardStub(
                url = "https://www.google.com/search?q=Taylor+Swift+Instagram",
                pageTitle = "Google Search",
                visibleText = "Please click here if you are not redirected within a few seconds.",
                genuineResultCount = 0
            )
        )
        assertFalse(
            BravePageClassifier.isGoogleSearchGuardStub(
                url = "https://www.google.com/search?q=Taylor+Swift+Instagram",
                pageTitle = "Google Search",
                visibleText = "Please click here...",
                genuineResultCount = 3
            )
        )
        assertFalse(
            BravePageClassifier.isGoogleSearchGuardStub(
                url = "https://search.brave.com/search?q=Taylor+Swift+Instagram",
                pageTitle = "Google Search",
                visibleText = "short",
                genuineResultCount = 0
            )
        )

        assertEquals(
            "https://www.instagram.com/taylorswift/",
            BravePageClassifier.synthesizeSocialUrlFromCardText(
                title = "Taylor Swift",
                sourceHeader = "Instagram\u00A0·\u00A0taylorswift",
                snippet = "282M followers",
                destinationPlatform = SocialPlatform.INSTAGRAM
            )
        )
        assertEquals(
            "https://www.facebook.com/Iswaryamenonofficial/",
            BravePageClassifier.synthesizeSocialUrlFromCardText(
                title = "Iswarya Menon (@Iswaryamenonofficial)",
                sourceHeader = "Facebook\u00A0·\u00A0Iswarya Menon",
                snippet = "4.9M followers",
                destinationPlatform = SocialPlatform.FACEBOOK
            )
        )
        assertEquals(
            "https://www.instagram.com/example_user/",
            BravePageClassifier.synthesizeSocialUrlFromCardText(
                title = "Example User",
                sourceHeader = "https://www.instagram.com › example_user",
                snippet = "Official profile",
                destinationPlatform = SocialPlatform.INSTAGRAM
            )
        )
        // Multi-word display name without @handle must NOT synthesize a fake username
        assertNull(
            BravePageClassifier.synthesizeSocialUrlFromCardText(
                title = "Iswarya Menon",
                sourceHeader = "Facebook\u00A0·\u00A0Iswarya Menon",
                snippet = "Actor",
                destinationPlatform = SocialPlatform.FACEBOOK
            )
        )
        // Generic word must be rejected
        assertNull(
            BravePageClassifier.synthesizeSocialUrlFromCardText(
                title = "Photos",
                sourceHeader = "Instagram · Photos",
                snippet = "",
                destinationPlatform = SocialPlatform.INSTAGRAM
            )
        )
    }

    @Test
    fun pipelineStage_usesSelectedSearchEngineLabels() {
        val google = com.shroud.crossprofile.core.model.SearchEngine.GOOGLE
        val brave = com.shroud.crossprofile.core.model.SearchEngine.BRAVE
        assertTrue(
            com.shroud.crossprofile.core.model.PipelineStage.OPENING_BRAVE_SEARCH
                .labelFor(google).contains("Google Search")
        )
        assertFalse(
            com.shroud.crossprofile.core.model.PipelineStage.OPENING_BRAVE_SEARCH
                .labelFor(google).contains("Brave")
        )
        assertTrue(
            com.shroud.crossprofile.core.model.PipelineStage.LOADING_RESULTS
                .detailFor(google).contains("Google Search")
        )
        assertTrue(
            com.shroud.crossprofile.core.model.PipelineStage.OPENING_BRAVE_SEARCH
                .labelFor(brave).contains("Brave Search")
        )
    }

    @Test
    fun supplementalCandidates_usesGoogleSearchEngineAttributionAndSocialCards() {
        val ai = JsonExtractionParser.parseSecondStage(
            rawText = """
                {
                  "person_name": "Iswarya Menon",
                  "source_platform": "INSTAGRAM",
                  "destination_platform": "FACEBOOK",
                  "destination_username": null,
                  "confidence": 0.0,
                  "uncertain": true,
                  "candidates": []
                }
            """.trimIndent(),
            personName = "Iswarya Menon",
            sourcePlatform = SocialPlatform.INSTAGRAM,
            destinationPlatform = SocialPlatform.FACEBOOK,
            modelUsed = "gemini-3.5-flash-lite"
        )
        val collection = com.shroud.crossprofile.core.model.SearchResultCollection(
            query = "Iswarya Menon Facebook official profile",
            searchUrl = "https://www.google.com/search?q=Iswarya+Menon+Facebook+official+profile",
            destinationPlatform = SocialPlatform.FACEBOOK,
            searchEngine = com.shroud.crossprofile.core.model.SearchEngine.GOOGLE,
            results = listOf(
                SearchResultItem(
                    position = 1,
                    title = "Iswarya Menon (@Iswaryamenonofficial)",
                    url = "https://www.google.com/goto?url=CAES_ENCRYPTED_FB",
                    snippet = "Facebook · Iswarya Menon • 4.9M followers",
                    section = "google_social_goto",
                    isSocialMatch = true
                )
            ),
            renderedPageText = "",
            diagnostics = com.shroud.crossprofile.core.model.ExtractionDiagnostics(
                searchUrl = "https://www.google.com/search?q=test",
                query = "test",
                searchEngine = com.shroud.crossprofile.core.model.SearchEngine.GOOGLE
            )
        )
        val merged = JsonExtractionParser.mergeWithSupplementalCandidates(ai, collection, SocialPlatform.FACEBOOK)
        assertEquals(1, merged.size)
        assertEquals("Iswaryamenonofficial", merged[0].username)
        assertTrue(merged[0].isHighConfidence)
        assertTrue(merged[0].reason.orEmpty().contains("Google Search"))
    }

    @Test
    fun safeLogger_redactsApiKeys() {
        val msg = "Headers: x-goog-api-key: AIzaSyDummyKeyValue123456789012345 Authorization: Bearer sk-1234567890abcdef12345678"
        val redacted = SafeLogger.redact(msg)
        assertFalse(redacted.contains("AIzaSyDummyKeyValue123456789012345"))
        assertFalse(redacted.contains("sk-1234567890abcdef12345678"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    // --- v1.1.0 Global OSINT Engines & Multi-Platform Tests ---

    @Test
    fun urlSanitizer_stripsTrackersAndPreservesFacebookProfileId() {
        assertEquals(
            "https://www.instagram.com/example/",
            com.shroud.crossprofile.osint.UrlSanitizer.clean("https://www.instagram.com/example/?igsh=abc123&utm_source=ig_web")
        )
        assertEquals(
            "https://www.facebook.com/profile.php?id=10001234567890",
            com.shroud.crossprofile.osint.UrlSanitizer.clean("https://www.facebook.com/profile.php?id=10001234567890&fbclid=IwAR999&mibextid=ZbWKwL")
        )
    }

    @Test
    fun usernameValidator_supportsGlobalPlatformsAndRejectsUnsafeUrls() {
        assertEquals(
            "https://www.youtube.com/@mkbhd",
            UsernameValidator.validateAndBuild("@mkbhd", SocialPlatform.YOUTUBE)?.canonicalUrl
        )
        assertEquals(
            "https://www.youtube.com/channel/UCBJycsmduvYEL83R_U4JriQ",
            UsernameValidator.validateAndBuild("UCBJycsmduvYEL83R_U4JriQ", SocialPlatform.YOUTUBE)?.canonicalUrl
        )
        assertEquals(
            "https://www.tiktok.com/@charlidamelio",
            UsernameValidator.validateAndBuild("@charlidamelio", SocialPlatform.TIKTOK)?.canonicalUrl
        )
        assertEquals(
            "https://x.com/example_user",
            UsernameValidator.validateAndBuild("@example_user", SocialPlatform.X)?.canonicalUrl
        )
        assertEquals(
            "https://www.threads.net/@zuck",
            UsernameValidator.validateAndBuild("@zuck", SocialPlatform.THREADS)?.canonicalUrl
        )
        assertEquals(
            "https://www.snapchat.com/add/example.snap",
            UsernameValidator.validateAndBuild("example.snap", SocialPlatform.SNAPCHAT)?.canonicalUrl
        )
        assertEquals(
            "https://www.linkedin.com/in/satyanadella/",
            UsernameValidator.validateAndBuild("in/satyanadella", SocialPlatform.LINKEDIN)?.canonicalUrl
        )
        assertEquals(
            "https://www.reddit.com/user/spez/",
            UsernameValidator.validateAndBuild("u/spez", SocialPlatform.REDDIT)?.canonicalUrl
        )
        assertEquals(
            "https://www.twitch.tv/shroud",
            UsernameValidator.validateAndBuild("shroud", SocialPlatform.TWITCH)?.canonicalUrl
        )
        assertEquals(
            "https://t.me/telegram",
            UsernameValidator.validateAndBuild("@telegram", SocialPlatform.TELEGRAM)?.canonicalUrl
        )
        assertEquals(
            "https://bsky.app/profile/bsky.app",
            UsernameValidator.validateAndBuild("bsky.app", SocialPlatform.BLUESKY)?.canonicalUrl
        )
        assertEquals(
            "https://github.com/torvalds",
            UsernameValidator.validateAndBuild("torvalds", SocialPlatform.GITHUB)?.canonicalUrl
        )
        assertEquals(
            "https://www.imdb.com/name/nm0000138/",
            UsernameValidator.validateAndBuild("nm0000138", SocialPlatform.IMDB)?.canonicalUrl
        )
        assertNull(UsernameValidator.validateAndBuild("http://insecure.example/user", SocialPlatform.WEBSITE))
        assertNull(UsernameValidator.validateAndBuild("https://127.0.0.1/admin", SocialPlatform.WEBSITE))
        assertNull(UsernameValidator.validateAndBuild("https://localhost:8080/x", SocialPlatform.OTHER))
        assertNotNull(UsernameValidator.validateAndBuild("SoundCloud", SocialPlatform.OTHER, "https://soundcloud.com/example"))
    }

    @Test
    fun wikidataParser_extractsOfficialGlobalHandlesAndRejectsDisambiguation() {
        val raw = """
            {
              "entities": {
                "Q999": {
                  "labels": { "en": { "value": "Sample Actor" } },
                  "descriptions": { "en": { "value": "Wikimedia disambiguation page" } },
                  "claims": { "P31": [{ "mainsnak": { "datavalue": { "value": { "id": "Q4167410" } } } }] }
                },
                "Q12345": {
                  "labels": { "en": { "value": "Sample Actor" } },
                  "descriptions": { "en": { "value": "Indian actor and producer" } },
                  "claims": {
                    "P31": [{ "mainsnak": { "datavalue": { "value": { "id": "Q5" } } } }],
                    "P2003": [{ "mainsnak": { "datavalue": { "value": "sampleactor" } } }],
                    "P2013": [{ "mainsnak": { "datavalue": { "value": "SampleActorOfficial" } } }],
                    "P11245": [{ "mainsnak": { "datavalue": { "value": "sampleactor" } } }],
                    "P7085": [{ "mainsnak": { "datavalue": { "value": "sampleactor_tt" } } }],
                    "P2002": [{ "mainsnak": { "datavalue": { "value": "sampleactorx" } } }],
                    "P856": [{ "mainsnak": { "datavalue": { "value": "https://sampleactor.example" } } }]
                  },
                  "sitelinks": { "enwiki": { "title": "Sample Actor" } }
                }
              }
            }
        """.trimIndent()
        val res = com.shroud.crossprofile.osint.WikidataOsintClient.parseEntitiesForPerson(raw, "Sample Actor", "actor")
        assertEquals("Q12345", res.entityId)
        val plats = res.matches.map { it.destinationPlatform }.toSet()
        assertTrue(SocialPlatform.INSTAGRAM in plats)
        assertTrue(SocialPlatform.FACEBOOK in plats)
        assertTrue(SocialPlatform.YOUTUBE in plats)
        assertTrue(SocialPlatform.TIKTOK in plats)
        assertTrue(SocialPlatform.X in plats)
        assertTrue(SocialPlatform.WEBSITE in plats)
        assertTrue(SocialPlatform.WIKIPEDIA in plats)
        assertEquals(listOf("https://sampleactor.example"), res.officialWebsites)
    }

    @Test
    fun usernamePivot_parsesRelMeJsonLdAndLinkBioAnchors() {
        val html = """
            <html>
            <head>
              <script type="application/ld+json">
                {"@context":"https://schema.org","@type":"Person","sameAs":["https://www.tiktok.com/@creatorx","https://www.youtube.com/@creatorx"]}
              </script>
            </head>
            <body>
              <a rel="me" href="https://bsky.app/profile/creatorx.bsky.social">Bluesky</a>
              <a href="https://www.instagram.com/creatorx/?igsh=track123">IG</a>
              <a href="https://soundcloud.com/creatorx">SC</a>
            </body>
            </html>
        """.trimIndent()
        val links = com.shroud.crossprofile.osint.UsernamePivotClient.parseSocialLinksFromHtml(
            html, "https://linktr.ee/creatorx", "Creator X"
        )
        assertTrue(links.any { it.destinationPlatform == SocialPlatform.TIKTOK && it.username == "creatorx" })
        assertTrue(links.any { it.destinationPlatform == SocialPlatform.YOUTUBE && it.username == "creatorx" })
        assertTrue(links.any { it.destinationPlatform == SocialPlatform.BLUESKY && it.confidence >= 0.90 })
        assertTrue(links.any { it.destinationPlatform == SocialPlatform.INSTAGRAM && !it.canonicalUrl.contains("igsh") })
        assertTrue(links.any { it.destinationPlatform == SocialPlatform.OTHER && it.customPlatformName == "SoundCloud" })
    }

    @Test
    fun globalOsintResolver_strictFallbackGateWorks() {
        val igOnly = listOf(
            com.shroud.crossprofile.core.model.MultiProfileMatch(
                personName = "Alice",
                destinationPlatform = SocialPlatform.INSTAGRAM,
                username = "alice",
                canonicalUrl = "https://www.instagram.com/alice/",
                confidence = 0.97,
                isTopMatch = true
            )
        )
        val igAndFb = igOnly + com.shroud.crossprofile.core.model.MultiProfileMatch(
            personName = "Alice",
            destinationPlatform = SocialPlatform.FACEBOOK,
            username = "alice.fb",
            canonicalUrl = "https://www.facebook.com/alice.fb/",
            confidence = 0.97,
            isTopMatch = true
        )
        val wikiOnly = listOf(
            com.shroud.crossprofile.core.model.MultiProfileMatch(
                personName = "Alice",
                destinationPlatform = SocialPlatform.WIKIPEDIA,
                username = "Alice",
                canonicalUrl = "https://en.wikipedia.org/wiki/Alice",
                confidence = 0.96,
                isTopMatch = true
            )
        )
        assertTrue(com.shroud.crossprofile.osint.GlobalOsintResolver.needsSearchFallback(emptyList(), null, true))
        // Bare Wikipedia article with zero social profiles still triggers fallback
        assertTrue(com.shroud.crossprofile.osint.GlobalOsintResolver.needsSearchFallback(wikiOnly, null, true))
        // Starting on FACEBOOK with INSTAGRAM already found -> opposite platform satisfied, NO fallback needed
        assertFalse(com.shroud.crossprofile.osint.GlobalOsintResolver.needsSearchFallback(igOnly, SocialPlatform.FACEBOOK, false))
        // Starting on INSTAGRAM with only INSTAGRAM found -> missing FACEBOOK, fallback IS needed
        assertTrue(com.shroud.crossprofile.osint.GlobalOsintResolver.needsSearchFallback(igOnly, SocialPlatform.INSTAGRAM, false))
        // Starting on INSTAGRAM with both IG and FB found -> NO fallback needed
        assertFalse(com.shroud.crossprofile.osint.GlobalOsintResolver.needsSearchFallback(igAndFb, SocialPlatform.INSTAGRAM, false))
        // Multi-Detection / Any-Screen mode: ANY verified social profile strictly bypasses Google/Brave!
        assertFalse(com.shroud.crossprofile.osint.GlobalOsintResolver.needsSearchFallback(igOnly, null, true))
        assertFalse(com.shroud.crossprofile.osint.GlobalOsintResolver.needsSearchFallback(igAndFb, null, true))
    }

    @Test
    fun multiDetectionParser_supportsUnlimitedPeopleWithoutSixCap() {
        val peopleJson = (1..12).joinToString(",") { i ->
            """{ "person_name": "Celebrity $i", "visible_username": "celeb_$i", "source_hint": "recognized celebrity photo", "confidence": 0.92 }"""
        }
        val raw = """{ "source_platform": "INSTAGRAM", "people": [$peopleJson] }"""
        val parsed = JsonExtractionParser.parseFirstStageMulti(raw, SocialPlatform.INSTAGRAM, "gemini-3.5-flash-lite")
        assertEquals(12, parsed.people.size)
        assertEquals("Celebrity 1", parsed.people.first().personName)
        assertEquals("Celebrity 12", parsed.people.last().personName)
    }

    @Test
    fun searchQueryBuilder_and_globalStage2Parser_coverAllPlatforms() {
        val q = SearchQueryBuilder.buildAllSocialsQuery("Example Star", "@examplestar")
        assertTrue(q.contains("YouTube") && q.contains("TikTok") && q.contains("Instagram") && q.contains("Facebook"))

        val sysPrompt = JsonExtractionParser.buildGlobalSecondStageSystemPrompt()
        assertTrue(sysPrompt.contains("YOUTUBE") && sysPrompt.contains("TIKTOK") && sysPrompt.contains("OTHER"))

        val raw = """
            {
              "person_name": "Example Star",
              "uncertain": false,
              "profiles": [
                { "platform": "YOUTUBE", "username": "@examplestar", "confidence": 0.96, "is_high_confidence": true, "reason": "Official YT" },
                { "platform": "TIKTOK", "username": "examplestar", "confidence": 0.91, "is_high_confidence": true, "reason": "Official TT" },
                { "platform": "OTHER", "custom_platform": "Patreon", "username": "examplestar", "url": "https://www.patreon.com/examplestar", "confidence": 0.80, "is_high_confidence": true }
              ]
            }
        """.trimIndent()
        val parsed = JsonExtractionParser.parseGlobalSecondStage(raw, "Example Star", null, "gemini-3.5-flash-lite")
        assertEquals(3, parsed.candidates.size)
        val collection = com.shroud.crossprofile.core.model.SearchResultCollection(
            query = q,
            searchUrl = "https://www.google.com/search?q=test",
            destinationPlatform = null,
            searchEngine = com.shroud.crossprofile.core.model.SearchEngine.GOOGLE,
            results = listOf(
                SearchResultItem(1, "X", "https://x.com/examplestar", "", isSocialMatch = true)
            ),
            renderedPageText = "",
            diagnostics = com.shroud.crossprofile.core.model.ExtractionDiagnostics(
                searchUrl = "https://www.google.com/search?q=test",
                query = q,
                searchEngine = com.shroud.crossprofile.core.model.SearchEngine.GOOGLE
            )
        )
        val merged = JsonExtractionParser.mergeWithGlobalSupplementalCandidates(parsed, collection)
        assertTrue(merged.any { it.destinationPlatform == SocialPlatform.YOUTUBE && it.isTopMatch })
        assertTrue(merged.any { it.destinationPlatform == SocialPlatform.TIKTOK && it.isTopMatch })
        assertTrue(merged.any { it.destinationPlatform == SocialPlatform.X })
        assertTrue(merged.any { it.destinationPlatform == SocialPlatform.OTHER && it.customPlatformName == "Patreon" })
    }

    @Test
    fun pipelineStage_includesOsintToolsBeforeFallback() {
        val wiki = com.shroud.crossprofile.core.model.PipelineStage.QUERYING_WIKIDATA
        val pivot = com.shroud.crossprofile.core.model.PipelineStage.RUNNING_USERNAME_PIVOT
        val fallback = com.shroud.crossprofile.core.model.PipelineStage.OPENING_BRAVE_SEARCH
        assertTrue(wiki.stepIndex < pivot.stepIndex)
        assertTrue(pivot.stepIndex < fallback.stepIndex)
        assertFalse(wiki.isFallbackStage)
        assertFalse(pivot.isFallbackStage)
        assertTrue(fallback.isFallbackStage)
    }

    @Test
    fun modelManager_weightedProgressTracksMultiArtifactPacksAccurately() {
        // 178 MB model + 5 MB tokenizer + 1 KB config; at 50% of the model file overall progress should be ~48.6%
        val wp = com.shroud.crossprofile.screening.OnDeviceModelManager.computeWeightedProgress(
            completedBytesBefore = 0L,
            currentCopied = 93_300_000L,
            contentLength = 186_600_000L,
            currentApproxBytes = 186_600_000L,
            remainingApproxBytes = 5_201_024L
        )
        assertFalse(wp.isIndeterminate)
        assertEquals(0.486f, wp.progress, 0.01f)
        assertEquals("93.3 MB", com.shroud.crossprofile.screening.OnDeviceModelManager.formatBytes(93_300_000L))
        assertEquals("500 KB", com.shroud.crossprofile.screening.OnDeviceModelManager.formatBytes(500_000L))

        // Unknown Content-Length past approx size switches cleanly to indeterminate mode
        val unknown = com.shroud.crossprofile.screening.OnDeviceModelManager.computeWeightedProgress(
            completedBytesBefore = 0L,
            currentCopied = 12_000_000L,
            contentLength = -1L,
            currentApproxBytes = 10_000_000L,
            remainingApproxBytes = 0L
        )
        assertTrue(unknown.isIndeterminate)
        assertEquals(12_000_000L, unknown.downloadedBytes)
    }

    @Test
    fun modelManager_canRunScreeningRequiresActualDependencyChain() {
        val mgr = com.shroud.crossprofile.screening.OnDeviceModelManager
        assertFalse(mgr.canRunScreening(emptySet()))
        assertFalse(mgr.canRunScreening(setOf("ocr_lang_english")))
        assertFalse(mgr.canRunScreening(setOf("riidact_ner")))
        assertFalse(mgr.canRunScreening(setOf("ppocr_v3_det")))
        assertTrue(mgr.canRunScreening(setOf("yunet_face")))
        assertTrue(mgr.canRunScreening(setOf("yolo11n_person")))
        assertTrue(mgr.canRunScreening(setOf("ppocr_v3_det", "ocr_lang_english")))
        assertFalse(mgr.canRunOcr(setOf("ocr_lang_english")))
        assertTrue(mgr.canRunOcr(setOf("ppocr_v3_det", "ocr_lang_english")))
    }

    @Test
    fun pipelineSnapshot_roundTripsBranchesMatchesAndStages() {
        val original = com.shroud.crossprofile.core.model.PipelineUiState(
            isRunning = false,
            stage = com.shroud.crossprofile.core.model.PipelineStage.COMPLETED,
            completedStages = setOf(
                com.shroud.crossprofile.core.model.PipelineStage.CAPTURING_SCREEN,
                com.shroud.crossprofile.core.model.PipelineStage.QUERYING_WIKIDATA,
                com.shroud.crossprofile.core.model.PipelineStage.RUNNING_USERNAME_PIVOT
            ),
            skippedStages = setOf(
                com.shroud.crossprofile.core.model.PipelineStage.OPENING_BRAVE_SEARCH
            ),
            activeProvider = AIProviderType.GEMINI,
            activeModelId = "gemini-3.5-flash-lite",
            sourcePlatform = SocialPlatform.FACEBOOK,
            destinationPlatform = SocialPlatform.INSTAGRAM,
            extractedName = "Alice",
            identifiedUsername = "alice_ig",
            destinationUrl = "https://www.instagram.com/alice_ig/",
            multiMatches = listOf(
                com.shroud.crossprofile.core.model.MultiProfileMatch(
                    personName = "Alice",
                    destinationPlatform = SocialPlatform.INSTAGRAM,
                    username = "alice_ig",
                    canonicalUrl = "https://www.instagram.com/alice_ig/",
                    confidence = 0.97,
                    isTopMatch = true,
                    sourceTag = "Wikidata"
                ),
                com.shroud.crossprofile.core.model.MultiProfileMatch(
                    personName = "Alice",
                    destinationPlatform = SocialPlatform.YOUTUBE,
                    username = "@alice_yt",
                    canonicalUrl = "https://www.youtube.com/@alice_yt",
                    confidence = 0.95,
                    isTopMatch = true,
                    sourceTag = "Wikidata"
                )
            ),
            personBranches = listOf(
                com.shroud.crossprofile.core.model.PersonBranchState(
                    id = "0:alice",
                    index = 0,
                    batchIndex = 0,
                    personName = "Alice",
                    status = com.shroud.crossprofile.core.model.PersonBranchStatus.OSINT_DONE,
                    wikidataHits = 2,
                    pivotHits = 0,
                    totalMatches = 2,
                    tookFallbackPath = false,
                    detail = "Resolved via OSINT"
                )
            ),
            resolutionSummary = "Wikidata",
            wikidataMatchCount = 2,
            wikidataStatus = "2 official handles found",
            currentBatchIndex = 0,
            totalBatches = 1,
            batchSize = 6
        )

        val rawJson = com.shroud.crossprofile.core.model.PipelineSnapshot.toJson(original)
        val restored = com.shroud.crossprofile.core.model.PipelineSnapshot.fromJson(rawJson)
        assertNotNull(restored)
        assertEquals(com.shroud.crossprofile.core.model.PipelineStage.COMPLETED, restored?.stage)
        assertEquals(2, restored?.multiMatches?.size)
        assertEquals(1, restored?.personBranches?.size)
        assertEquals(com.shroud.crossprofile.core.model.PersonBranchStatus.OSINT_DONE, restored?.personBranches?.first()?.status)
        assertTrue(com.shroud.crossprofile.core.model.PipelineStage.OPENING_BRAVE_SEARCH in restored!!.skippedStages)
        assertEquals("alice_ig", restored.identifiedUsername)
    }

    @Test
    fun historyGrouping_collapsesDuplicateScreenshotRowsIntoSingleCard() {
        val sharedThumb = "/data/user/0/com.shroud.crossprofile/files/history_thumbs/shot_1.jpg"
        val r1 = com.shroud.crossprofile.data.db.IdentificationEntity(
            id = 1L, personName = "Alice", sourcePlatform = "FACEBOOK",
            destinationPlatform = "INSTAGRAM", destinationUsername = "alice_ig",
            destinationUrl = "https://www.instagram.com/alice_ig/",
            aiProvider = "GEMINI", modelId = "gemini-3.5-flash-lite",
            extractionLevel = "Wikidata", confidence = 0.97, outcome = "SUCCESS",
            thumbnailPath = sharedThumb, timestampMs = 2000L
        )
        val r2 = com.shroud.crossprofile.data.db.IdentificationEntity(
            id = 2L, personName = "Alice", sourcePlatform = "FACEBOOK",
            destinationPlatform = "YOUTUBE", destinationUsername = "@alice_yt",
            destinationUrl = "https://www.youtube.com/@alice_yt",
            aiProvider = "GEMINI", modelId = "gemini-3.5-flash-lite",
            extractionLevel = "Wikidata", confidence = 0.95, outcome = "SUCCESS",
            thumbnailPath = sharedThumb, timestampMs = 1990L
        )
        val r3 = com.shroud.crossprofile.data.db.IdentificationEntity(
            id = 3L, personName = "Bob", sourcePlatform = "INSTAGRAM",
            destinationPlatform = "FACEBOOK", destinationUsername = "bob_fb",
            destinationUrl = "https://www.facebook.com/bob_fb/",
            aiProvider = "GEMINI", modelId = "gemini-3.5-flash-lite",
            extractionLevel = "Google Search", confidence = 0.88, outcome = "SUCCESS",
            thumbnailPath = "/data/user/0/com.shroud.crossprofile/files/history_thumbs/shot_2.jpg",
            timestampMs = 1000L
        )
        val groups = com.shroud.crossprofile.ui.screens.groupHistoryByScreenshot(listOf(r1, r2, r3))
        assertEquals(2, groups.size)
        assertEquals(2, groups[0].entries.size)
        assertEquals(2, groups[0].pipelineState.multiMatches.size)
        assertEquals(1, groups[1].entries.size)
    }
}
