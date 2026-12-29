package com.shroud.crossprofile.pipeline

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.shroud.crossprofile.MainActivity
import com.shroud.crossprofile.ai.AIProvider
import com.shroud.crossprofile.ai.AIProviderManager
import com.shroud.crossprofile.ai.JsonExtractionParser
import com.shroud.crossprofile.browser.BravePageClassifier
import com.shroud.crossprofile.browser.BraveParallelScraper
import com.shroud.crossprofile.browser.BraveSearchHostActivity
import com.shroud.crossprofile.browser.BraveSearchSessionBridge
import com.shroud.crossprofile.core.model.AIProviderException
import com.shroud.crossprofile.core.model.BraveSearchException
import com.shroud.crossprofile.core.model.DetectedPerson
import com.shroud.crossprofile.core.model.GlobalProfileIdentificationResult
import com.shroud.crossprofile.core.model.IdentificationOutcome
import com.shroud.crossprofile.core.model.MultiProfileMatch
import com.shroud.crossprofile.core.model.PipelineStage
import com.shroud.crossprofile.core.model.PipelineUiState
import com.shroud.crossprofile.core.model.SearchEngine
import com.shroud.crossprofile.core.model.SearchResultCollection
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.model.TriggerSource
import com.shroud.crossprofile.core.preferences.AppPreferences
import com.shroud.crossprofile.core.preferences.UserPreferences
import com.shroud.crossprofile.core.util.ImageUtils
import com.shroud.crossprofile.core.util.SafeLogger
import com.shroud.crossprofile.core.util.SearchQueryBuilder
import com.shroud.crossprofile.core.util.UsernameValidator
import com.shroud.crossprofile.data.repository.HistoryRepository
import com.shroud.crossprofile.osint.GlobalOsintResolver
import com.shroud.crossprofile.platform.ProfileLauncher
import com.shroud.crossprofile.platform.SocialPlatformDetector
import com.shroud.crossprofile.screening.OnDeviceScreenshotScreener
import com.shroud.crossprofile.trigger.MultiResultsBubbleService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * OSINT-First CrossProfile pipeline (v1.1.0):
 *
 * 1. **Stage 1 (AI Vision Call 1):** Identifies person(s) & celebrities from the screenshot.
 * 2. **Primary Resolution (NO WebView, NO CAPTCHA, NO AI Call 2):**
 *    - **Tool 1:** Wikidata Knowledge Graph (CC0 1.0) — official handles across IG, FB, YT, TikTok, X,
 *      Threads, Snapchat, LinkedIn, Reddit, Twitch, Telegram, Bluesky, GitHub, Pinterest, Spotify, IMDb, Wikipedia, Website.
 *    - **Tool 2:** Native Kotlin Username Pivot (MIT Maigret/Sherlock patterns) + Link-in-Bio / `rel="me"` / `sameAs` crawler.
 * 3. **Strict Fallback ONLY when Tool 1 + Tool 2 yield insufficient results:**
 *    - Scrapes the user's selected search engine (**Google Search** or **Brave Search**) using multi-platform keywords.
 *    - Sends scraped data to **AI Call 2** (`identifyAllSocialProfiles`) with a global system prompt extracting ALL platforms worldwide.
 * 4. **Smart Delivery:**
 *    - Single-profile FB ⇄ IG mode (Multi-Detection OFF): auto-launches opposite app if found, plus keeps minimized bubble if extra platforms exist.
 *    - Multi-Detection / Any-Screen mode: pops open the full dynamic multi-platform floating bubble!
 */
class IdentificationPipeline(
    private val context: Context,
    private val providerManager: AIProviderManager,
    private val platformDetector: SocialPlatformDetector,
    private val preferences: AppPreferences,
    private val historyRepository: HistoryRepository,
    private val screenshotScreener: OnDeviceScreenshotScreener,
    private val osintResolver: GlobalOsintResolver = GlobalOsintResolver()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activeJob: Job? = null

    fun startWithScreenshot(
        screenshotBytes: ByteArray,
        triggerSource: TriggerSource,
        platformHint: SocialPlatform? = null
    ) {
        if (activeJob?.isActive == true) {
            SafeLogger.w(TAG, "Ignoring duplicate workflow trigger while a run is active")
            return
        }

        scope.launch {
            val prefs = preferences.current()
            val showForeground = prefs.showPipelineInForeground
            if (showForeground) openProcessingScreen()

            PipelineController.update {
                PipelineUiState(
                    isRunning = true,
                    stage = PipelineStage.DETECTING_PLATFORM,
                    completedStages = setOf(PipelineStage.CAPTURING_SCREEN),
                    triggerSource = triggerSource,
                    searchEngine = prefs.searchEngine,
                    startedAtMs = System.currentTimeMillis()
                )
            }
            PipelineNotificationHelper.showStep(
                context = context,
                activeStepIndex = 1,
                title = "CrossProfile",
                detail = "Detecting active app…",
                ongoing = true
            )

            val detected = platformHint ?: platformDetector.detectCurrentOrRecent().platform
            if (detected == null) {
                launchOtherAppPipeline(screenshotBytes, triggerSource, prefs)
            } else {
                launchSocialAppPipeline(screenshotBytes, detected, triggerSource, prefs)
            }
        }
    }

    fun cancelActive() {
        BraveSearchSessionBridge.cancelActive("Cancelled by user.")
        activeJob?.cancel()
        activeJob = null
        ImageUtils.cleanupTempFiles(context.cacheDir)
        PipelineController.update {
            it.copy(
                isRunning = false,
                stage = PipelineStage.CANCELLED,
                pendingScreenshotBytes = null,
                finishedAtMs = System.currentTimeMillis()
            )
        }
        PipelineNotificationHelper.showStep(
            context = context,
            activeStepIndex = 0,
            title = "CrossProfile cancelled",
            detail = "Identification stopped.",
            badgeText = "Cancelled",
            ongoing = false,
            failed = false
        )
    }

    private fun launchOtherAppPipeline(
        screenshotBytes: ByteArray,
        triggerSource: TriggerSource,
        prefs: UserPreferences
    ) {
        val showForeground = prefs.showPipelineInForeground
        activeJob = scope.launch {
            val thumbPath = ImageUtils.saveHistoryThumbnail(context.filesDir, screenshotBytes)
            try {
                if (prefs.onDeviceScreeningEnabled && triggerSource != TriggerSource.MANUAL_IMAGE_PICK) {
                    PipelineNotificationHelper.showStep(
                        context = context,
                        activeStepIndex = 1,
                        title = "On-device screening",
                        detail = "Checking for faces, people, or names locally…",
                        ongoing = true
                    )
                    when (val screening = screenshotScreener.screen(
                        jpegBytes = screenshotBytes,
                        enabledOcrLanguages = prefs.ocrLanguagePacks,
                        nerModelId = prefs.nerModelId
                    )) {
                        is OnDeviceScreenshotScreener.ScreeningResult.Skip -> {
                            SafeLogger.i(TAG, "Skipped AI (no face/person/name) in ${screening.latencyMs}ms")
                            PipelineController.update {
                                it.copy(
                                    isRunning = false,
                                    stage = PipelineStage.COMPLETED,
                                    errorTitle = "Skipped AI (tokens saved)",
                                    errorMessage = "${screening.reason} (${screening.latencyMs} ms)",
                                    finishedAtMs = System.currentTimeMillis()
                                )
                            }
                            PipelineNotificationHelper.showStep(
                                context = context,
                                activeStepIndex = 1,
                                title = "Skipped AI • 0 tokens used",
                                detail = "No face, person, or name detected (${screening.latencyMs} ms).",
                                badgeText = "Saved",
                                ongoing = false
                            )
                            ImageUtils.deleteFileQuietly(thumbPath)
                            return@launch
                        }
                        is OnDeviceScreenshotScreener.ScreeningResult.ModelsMissing -> {
                            PipelineController.reportError(
                                title = "Download on-device models",
                                message = screening.detail,
                                hint = "Open Settings → On-Device Models to install YuNet (0.23 MB), or turn off On-Device Screening."
                            )
                            PipelineNotificationHelper.showStep(
                                context = context,
                                activeStepIndex = 1,
                                title = "On-device models needed",
                                detail = screening.detail,
                                badgeText = "Setup",
                                ongoing = false,
                                failed = true
                            )
                            ImageUtils.deleteFileQuietly(thumbPath)
                            return@launch
                        }
                        is OnDeviceScreenshotScreener.ScreeningResult.Pass -> {
                            SafeLogger.i(TAG, "On-device screening passed via ${screening.stage} in ${screening.latencyMs}ms")
                        }
                    }
                }

                val provider = providerManager.resolveActiveProvider()
                PipelineController.update {
                    it.copy(
                        isRunning = true,
                        stage = PipelineStage.EXTRACTING_NAME,
                        completedStages = it.completedStages + PipelineStage.DETECTING_PLATFORM,
                        activeProvider = provider.type,
                        activeModelId = provider.modelId,
                        triggerSource = triggerSource
                    )
                }
                PipelineNotificationHelper.showStep(
                    context = context,
                    activeStepIndex = 2,
                    title = "CrossProfile • ${provider.type.shortName}",
                    detail = "Finding names & celebrities in screenshot…",
                    ongoing = true
                )

                val multi = withTimeout(AI_CALL_TIMEOUT_MS) {
                    provider.extractProfilesFromImage(screenshotBytes, SocialPlatform.INSTAGRAM)
                }
                if (!multi.isUsable) {
                    val msg = "No recognizable people or names found in the screenshot."
                    PipelineController.reportError("No profiles found", msg, "Capture a clearer image or profile.")
                    PipelineNotificationHelper.showStep(context, 2, "No profiles found", msg, "Done", ongoing = false, failed = true)
                    return@launch
                }

                runGlobalResolutionPipeline(
                    provider = provider,
                    sourcePlatform = null,
                    people = multi.people,
                    thumbPath = thumbPath,
                    showForeground = showForeground,
                    multiMode = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handlePipelineException(e, showForeground, prefs.searchEngine)
            } finally {
                ImageUtils.cleanupTempFiles(context.cacheDir)
                activeJob = null
            }
        }
    }

    private fun launchSocialAppPipeline(
        screenshotBytes: ByteArray,
        sourcePlatform: SocialPlatform,
        triggerSource: TriggerSource,
        prefs: UserPreferences
    ) {
        val destinationPlatform = sourcePlatform.opposite()
        val showForeground = prefs.showPipelineInForeground
        val multiMode = prefs.multiDetectionEnabled

        activeJob = scope.launch {
            val thumbPath = ImageUtils.saveHistoryThumbnail(context.filesDir, screenshotBytes)
            try {
                val provider = providerManager.resolveActiveProvider()
                PipelineController.update {
                    it.copy(
                        isRunning = true,
                        stage = PipelineStage.EXTRACTING_NAME,
                        completedStages = it.completedStages + PipelineStage.DETECTING_PLATFORM,
                        activeProvider = provider.type,
                        activeModelId = provider.modelId,
                        sourcePlatform = sourcePlatform,
                        destinationPlatform = destinationPlatform,
                        triggerSource = triggerSource
                    )
                }
                PipelineNotificationHelper.showStep(
                    context = context,
                    activeStepIndex = 2,
                    title = "CrossProfile • ${provider.type.shortName}",
                    detail = if (multiMode) {
                        "Multi-Detecting all names & celebrities…"
                    } else {
                        "Reading ${sourcePlatform.displayName} profile name…"
                    },
                    ongoing = true
                )

                val detectedPeople: List<DetectedPerson> = if (multiMode) {
                    val multi = withTimeout(AI_CALL_TIMEOUT_MS) {
                        provider.extractProfilesFromImage(screenshotBytes, sourcePlatform)
                    }
                    if (!multi.isUsable) {
                        val msg = "No recognizable profiles or celebrities found in the screenshot."
                        PipelineController.reportError("No profiles found", msg, "Ensure names or faces are clearly visible.")
                        PipelineNotificationHelper.showStep(context, 2, "No profiles found", msg, "Error", ongoing = false, failed = true)
                        return@launch
                    }
                    multi.people
                } else {
                    val extraction = withTimeout(AI_CALL_TIMEOUT_MS) {
                        provider.extractProfileFromImage(screenshotBytes, sourcePlatform)
                    }
                    if (!extraction.isUsable) {
                        val msg = "${provider.type.shortName} could not read a ${sourcePlatform.displayName} profile name."
                        recordHistorySafe(
                            extraction.personName, sourcePlatform, extraction.visibleUsername,
                            destinationPlatform, null, null, null, provider, null,
                            extraction.confidence, IdentificationOutcome.FAILED, msg, thumbPath
                        )
                        PipelineController.reportError("Profile name not identifiable", msg, "Ensure the profile header is clearly visible.")
                        PipelineNotificationHelper.showStep(context, 2, "Name not found", msg, "Error", ongoing = false, failed = true)
                        return@launch
                    }
                    listOf(
                        DetectedPerson(
                            personName = extraction.personName,
                            visibleUsername = extraction.visibleUsername,
                            sourceHint = extraction.additionalContext,
                            confidence = extraction.confidence
                        )
                    )
                }

                runGlobalResolutionPipeline(
                    provider = provider,
                    sourcePlatform = sourcePlatform,
                    people = detectedPeople,
                    thumbPath = thumbPath,
                    showForeground = showForeground,
                    multiMode = multiMode
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handlePipelineException(e, showForeground, prefs.searchEngine)
            } finally {
                ImageUtils.cleanupTempFiles(context.cacheDir)
                activeJob = null
            }
        }
    }

    /**
     * Executes Tool 1 (Wikidata) + Tool 2 (Native Kotlin Username Pivot & Link-in-Bio Crawler) FIRST.
     * Reserves Google/Brave Search scraping + global AI Call 2 STRICTLY as a fallback when those
     * two engines return insufficient matches.
     */
    private suspend fun runGlobalResolutionPipeline(
        provider: AIProvider,
        sourcePlatform: SocialPlatform?,
        people: List<DetectedPerson>,
        thumbPath: String?,
        showForeground: Boolean,
        multiMode: Boolean
    ) {
        val startMs = System.currentTimeMillis()
        val activeEngine = preferences.current().searchEngine
        val firstPerson = people.first()

        PipelineController.update {
            it.copy(
                extractedName = firstPerson.personName,
                extractedSourceUsername = firstPerson.visibleUsername,
                extractionConfidence = firstPerson.confidence,
                completedStages = it.completedStages + PipelineStage.DETECTING_PLATFORM + PipelineStage.EXTRACTING_NAME,
                stage = PipelineStage.IDENTIFYING_USERNAME,
                multiProgressLabel = "Checking Wikidata & native pivots (${people.size})…"
            )
        }
        PipelineNotificationHelper.showStep(
            context = context,
            activeStepIndex = 3,
            title = "Checking Wikidata & Pivots",
            detail = "Looking up ${people.joinToString { it.personName }.take(60)}…",
            badgeText = "OSINT",
            ongoing = true
        )

        // -------- PHASE 1: PRIMARY OSINT ENGINES (Tool 1 + Tool 2) --------
        val primaryResolutions = people.map { person ->
            scope.async(Dispatchers.IO) {
                osintResolver.resolvePerson(
                    person = person,
                    sourcePlatform = sourcePlatform,
                    multiMode = multiMode
                )
            }
        }.awaitAll()

        val allMatches = mutableListOf<MultiProfileMatch>()
        val fallbackPeople = mutableListOf<DetectedPerson>()
        var anyWikidata = false
        var anyPivot = false

        for (res in primaryResolutions) {
            if (res.usedWikidata) anyWikidata = true
            if (res.usedPivot) anyPivot = true
            allMatches.addAll(res.matches)
            if (res.needsFallbackSearch) {
                fallbackPeople.add(res.person)
            }
        }

        SafeLogger.i(
            TAG,
            "Primary OSINT finished in ${System.currentTimeMillis() - startMs} ms: " +
                "matches=${allMatches.size}, wikidata=$anyWikidata, pivot=$anyPivot, " +
                "fallbackNeeded=${fallbackPeople.size}/${people.size}"
        )

        var captchaHit = false
        var usedFallbackSearch = false

        // -------- PHASE 2: STRICT FALLBACK (Google/Brave + Global AI Call 2) --------
        if (fallbackPeople.isNotEmpty()) {
            usedFallbackSearch = true
            val fallbackMatches = runFallbackWebSearch(
                provider = provider,
                sourcePlatform = sourcePlatform,
                people = fallbackPeople,
                activeEngine = activeEngine,
                showForeground = showForeground,
                onCaptcha = { captchaHit = true }
            )
            allMatches.addAll(fallbackMatches)
        } else {
            SafeLogger.i(TAG, "Skipping Brave/Google Search & AI Call 2 — Tool 1/Tool 2 satisfied all targets!")
        }

        // Preserve any handle directly visible on the active source screen (e.g. FB or IG)
        if (sourcePlatform != null) {
            people.distinctBy { it.personName.lowercase() }.forEach { person ->
                val rawSourceUser = person.visibleUsername ?: return@forEach
                val validated = UsernameValidator.validateAndBuild(rawSourceUser, sourcePlatform) ?: return@forEach
                val alreadyExists = allMatches.any {
                    it.personName.equals(person.personName, ignoreCase = true) &&
                        it.destinationPlatform == sourcePlatform &&
                        it.username.equals(validated.username, ignoreCase = true)
                }
                if (!alreadyExists) {
                    val hasOther = allMatches.any {
                        it.personName.equals(person.personName, ignoreCase = true) &&
                            it.destinationPlatform == sourcePlatform
                    }
                    allMatches.add(
                        MultiProfileMatch(
                            personName = person.personName,
                            destinationPlatform = sourcePlatform,
                            username = validated.username,
                            canonicalUrl = validated.canonicalUrl,
                            confidence = 0.96,
                            reason = "Visible on ${sourcePlatform.displayName} screen",
                            isTopMatch = !hasOther,
                            sourceTag = "Screen"
                        )
                    )
                }
            }
        }

        val matches = GlobalOsintResolver.normalizeAndDedupeMatches(allMatches)
        val totalMs = System.currentTimeMillis() - startMs
        val sourceSummary = buildList {
            if (anyWikidata) add("Wikidata")
            if (anyPivot) add("Username Pivot / Link-in-Bio")
            if (usedFallbackSearch) add("${activeEngine.displayName} (Fallback)")
        }.joinToString(" + ").ifBlank { "No sources matched" }

        SafeLogger.i(TAG, "Global resolution complete: ${matches.size} matches in ${totalMs}ms via [$sourceSummary]")

        if (matches.isEmpty()) {
            val msg = if (captchaHit) {
                "${activeEngine.displayName} verification was cancelled or did not complete. Retry to verify in the browser."
            } else {
                "No verified social profiles could be matched via Wikidata, pivots, or ${activeEngine.displayName}."
            }
            PipelineController.reportError(
                if (captchaHit) "${activeEngine.shortName} verification required" else "No matches found",
                msg,
                "Try again once verified or capture a clearer screenshot."
            )
            PipelineNotificationHelper.showStep(context, 7, "No matches found", msg, "Done", ongoing = false, failed = true)
            return
        }

        // Persist top matches (up to 3 platforms per person, preferring opposite swap platform first)
        matches.groupBy { it.personName.lowercase() }.values.forEach { personMatches ->
            val topPerPlatform = personMatches.filter { it.isTopMatch }
            val ordered = if (sourcePlatform != null && sourcePlatform.isCoreSwapPlatform) {
                topPerPlatform.sortedBy { if (it.destinationPlatform == sourcePlatform.opposite()) 0 else it.destinationPlatform.sortOrder }
            } else {
                topPerPlatform.sortedBy { it.destinationPlatform.sortOrder }
            }
            val personObj = people.firstOrNull { it.personName.equals(personMatches.first().personName, ignoreCase = true) }
            ordered.take(3).forEach { top ->
                recordHistorySafe(
                    personName = top.personName,
                    sourcePlatform = sourcePlatform,
                    sourceUsername = personObj?.visibleUsername,
                    destinationPlatform = top.destinationPlatform,
                    customPlatformName = top.customPlatformName,
                    destinationUsername = top.username,
                    destinationUrl = top.canonicalUrl,
                    provider = provider,
                    extractionLevel = top.sourceTag ?: sourceSummary,
                    confidence = top.confidence,
                    outcome = IdentificationOutcome.SUCCESS,
                    errorSummary = null,
                    thumbnailPath = thumbPath
                )
            }
        }

        val preferredDest = sourcePlatform?.takeIf { it.isCoreSwapPlatform }?.opposite()
        val oppositeTop = preferredDest?.let { dest ->
            matches.firstOrNull { it.destinationPlatform == dest && it.isTopMatch }
        }
        val primaryMatch = oppositeTop
            ?: matches.filter { it.isTopMatch }.maxByOrNull { it.confidence }
            ?: matches.first()

        PipelineController.update {
            it.copy(
                isRunning = false,
                stage = PipelineStage.COMPLETED,
                completedStages = buildSet {
                    add(PipelineStage.CAPTURING_SCREEN)
                    add(PipelineStage.DETECTING_PLATFORM)
                    add(PipelineStage.EXTRACTING_NAME)
                    if (usedFallbackSearch) {
                        add(PipelineStage.OPENING_BRAVE_SEARCH)
                        add(PipelineStage.LOADING_RESULTS)
                        add(PipelineStage.SCRAPING_CONTENT)
                        add(PipelineStage.SENDING_TO_AI)
                    }
                    add(PipelineStage.IDENTIFYING_USERNAME)
                    add(PipelineStage.VALIDATING_DESTINATION)
                    add(PipelineStage.OPENING_PROFILE)
                },
                searchEngine = activeEngine,
                identifiedUsername = primaryMatch.username,
                destinationPlatform = primaryMatch.destinationPlatform,
                destinationUrl = primaryMatch.canonicalUrl,
                identificationConfidence = primaryMatch.confidence,
                identificationReason = primaryMatch.reason,
                multiMatches = matches,
                multiProgressLabel = null,
                resolutionSummary = sourceSummary,
                finishedAtMs = System.currentTimeMillis()
            )
        }

        val singleSwapAutoOpen = sourcePlatform != null && sourcePlatform.isCoreSwapPlatform &&
            !multiMode && oppositeTop != null

        if (singleSwapAutoOpen) {
            val target = UsernameValidator.validateAndBuild(
                oppositeTop!!.username,
                oppositeTop.destinationPlatform,
                directUrl = oppositeTop.canonicalUrl
            )
            if (target != null) {
                val customPkg = preferences.current().customPackageFor(oppositeTop.destinationPlatform)
                ProfileLauncher.launch(context, target, customPackageName = customPkg)
            }
            // If extra worldwide profiles were also found, park the bubble minimized so user can browse them anytime!
            if (matches.size > 1 && Settings.canDrawOverlays(context)) {
                MultiResultsBubbleService.show(context, matches, startExpanded = false)
            }
        } else {
            if (showForeground) openProcessingScreen()
            if (Settings.canDrawOverlays(context)) {
                MultiResultsBubbleService.show(context, matches, startExpanded = true)
            } else if (!showForeground) {
                openProcessingScreen()
            }
        }

        val personCount = matches.map { it.personName.lowercase() }.distinct().size
        val platformCount = matches.map { it.platformStorageKey() }.distinct().size
        PipelineNotificationHelper.showStep(
            context = context,
            activeStepIndex = 7,
            title = "Found $personCount ${if (personCount == 1) "person" else "people"} • $platformCount platforms",
            detail = if (Settings.canDrawOverlays(context)) {
                "Tap the bubble for all links ($sourceSummary)."
            } else {
                "Tap to view discovered social profiles ($sourceSummary)."
            },
            badgeText = "${matches.size} links",
            ongoing = false,
            allComplete = true
        )
    }

    /**
     * Runs ONE global multi-platform search query per person needing fallback (Google or Brave),
     * then sends the scraped webpage data to AI Call 2 (`identifyAllSocialProfiles`) with a
     * global system prompt extracting ALL platforms worldwide.
     */
    private suspend fun runFallbackWebSearch(
        provider: AIProvider,
        sourcePlatform: SocialPlatform?,
        people: List<DetectedPerson>,
        activeEngine: SearchEngine,
        showForeground: Boolean,
        onCaptcha: () -> Unit
    ): List<MultiProfileMatch> {
        val total = people.size
        val tasks = people.mapIndexed { idx, person ->
            val query = SearchQueryBuilder.buildAllSocialsQuery(person.personName, person.visibleUsername)
            BraveParallelScraper.BatchTask(
                key = "$idx",
                query = query,
                searchUrl = SearchQueryBuilder.buildSearchUrl(query, activeEngine),
                destinationPlatform = null
            )
        }
        val personByKey = people.mapIndexed { idx, p -> "$idx" to p }.toMap()

        PipelineController.update {
            it.copy(
                stage = if (showForeground) PipelineStage.OPENING_BRAVE_SEARCH else PipelineStage.LOADING_RESULTS,
                searchEngine = activeEngine,
                searchQuery = tasks.firstOrNull()?.query,
                searchUrl = tasks.firstOrNull()?.searchUrl,
                completedStages = it.completedStages +
                    (if (showForeground) emptySet() else setOf(PipelineStage.OPENING_BRAVE_SEARCH)),
                multiProgressLabel = "Fallback: searching $total via ${activeEngine.displayName}…"
            )
        }
        PipelineNotificationHelper.showStep(
            context = context,
            activeStepIndex = 4,
            title = "Fallback • ${activeEngine.displayName}",
            detail = "Wikidata/pivots incomplete — searching all platforms…",
            badgeText = "0 / $total",
            ongoing = true
        )

        val aiTasks = mutableListOf<Deferred<List<MultiProfileMatch>>>()
        var finishedCount = 0
        val pendingCaptchaTasks = mutableListOf<BraveParallelScraper.BatchTask>()

        fun enqueueGlobalAi(task: BraveParallelScraper.BatchTask, collection: SearchResultCollection) {
            val person = personByKey[task.key] ?: return
            PipelineController.update {
                it.copy(
                    stage = PipelineStage.SENDING_TO_AI,
                    completedStages = it.completedStages +
                        PipelineStage.OPENING_BRAVE_SEARCH +
                        PipelineStage.LOADING_RESULTS +
                        PipelineStage.SCRAPING_CONTENT,
                    searchEngine = activeEngine,
                    searchQuery = task.query,
                    searchUrl = task.searchUrl,
                    extractionDiagnostics = collection.diagnostics,
                    scrapedResultsCount = collection.results.size,
                    multiProgressLabel = "Fallback AI ($finishedCount/$total): ${person.personName}…"
                )
            }
            aiTasks.add(
                scope.async(Dispatchers.IO) {
                    val globalResult = runCatching {
                        withTimeout(AI_CALL_TIMEOUT_MS) {
                            provider.identifyAllSocialProfiles(
                                personName = person.personName,
                                sourcePlatform = sourcePlatform,
                                scrapedSearchResults = collection
                            )
                        }
                    }.getOrNull() ?: GlobalProfileIdentificationResult(
                        personName = person.personName,
                        sourcePlatform = sourcePlatform,
                        candidates = emptyList(),
                        isUncertain = true
                    )

                    JsonExtractionParser.mergeWithGlobalSupplementalCandidates(
                        aiResult = globalResult,
                        collection = collection,
                        maxTotal = 24
                    )
                }
            )
        }

        if (showForeground) {
            var userCancelled = false
            for ((idx, task) in tasks.withIndex()) {
                if (userCancelled) break
                val label = "${idx + 1}/$total"
                val collection = runCatching {
                    executeForegroundSearch(task, label)
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    SafeLogger.w(TAG, "Foreground fallback search failed for '${task.query}': ${err.message}")
                    if (err is BraveSearchException && (
                            err.isCaptchaChallenge ||
                                err.message.contains("cancelled", ignoreCase = true) ||
                                err.message.contains("closed", ignoreCase = true)
                            )
                    ) {
                        if (err.isCaptchaChallenge) onCaptcha()
                        userCancelled = true
                    }
                }.getOrNull()

                finishedCount++
                if (collection != null) enqueueGlobalAi(task, collection)
            }
        } else {
            BraveParallelScraper.scrapeBatch(context, tasks) { outcome ->
                when (outcome) {
                    is BraveParallelScraper.TaskOutcome.Success -> {
                        finishedCount++
                        enqueueGlobalAi(outcome.task, outcome.collection)
                    }
                    is BraveParallelScraper.TaskOutcome.Captcha -> {
                        onCaptcha()
                        pendingCaptchaTasks.add(outcome.task)
                    }
                    is BraveParallelScraper.TaskOutcome.Failed -> {
                        finishedCount++
                        SafeLogger.w(TAG, "Background fallback scrape failed on '${outcome.task.query}': ${outcome.reason}")
                    }
                }
            }

            var userCancelledVerification = false
            var guard = 0
            while (pendingCaptchaTasks.isNotEmpty() && !userCancelledVerification && guard < total) {
                guard++
                val verifyTask = pendingCaptchaTasks.removeAt(0)
                val verifyPerson = personByKey[verifyTask.key]?.personName ?: verifyTask.query
                PipelineNotificationHelper.showStep(
                    context = context,
                    activeStepIndex = 4,
                    title = "${activeEngine.shortName} verification needed",
                    detail = "Complete verification to continue \"$verifyPerson\"…",
                    badgeText = "Verify",
                    ongoing = true
                )
                val verified = runCatching {
                    executeSearchForVerification(
                        query = verifyTask.query,
                        searchUrl = verifyTask.searchUrl,
                        destinationPlatform = null,
                        engine = activeEngine
                    )
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    if (err is BraveSearchException && (
                            err.isCaptchaChallenge ||
                                err.message.contains("cancelled", ignoreCase = true) ||
                                err.message.contains("closed", ignoreCase = true)
                            )
                    ) {
                        userCancelledVerification = true
                    }
                }.getOrNull()

                finishedCount++
                if (verified != null) enqueueGlobalAi(verifyTask, verified)

                if (pendingCaptchaTasks.isNotEmpty() && !userCancelledVerification) {
                    val retryBatch = pendingCaptchaTasks.toList()
                    pendingCaptchaTasks.clear()
                    BraveParallelScraper.scrapeBatch(context, retryBatch) { outcome ->
                        when (outcome) {
                            is BraveParallelScraper.TaskOutcome.Success -> {
                                finishedCount++
                                enqueueGlobalAi(outcome.task, outcome.collection)
                            }
                            is BraveParallelScraper.TaskOutcome.Captcha -> {
                                onCaptcha()
                                pendingCaptchaTasks.add(outcome.task)
                            }
                            is BraveParallelScraper.TaskOutcome.Failed -> {
                                finishedCount++
                            }
                        }
                    }
                }
            }
        }

        return aiTasks.awaitAll().flatten()
    }

    private suspend fun executeForegroundSearch(
        task: BraveParallelScraper.BatchTask,
        progressLabel: String
    ): SearchResultCollection {
        val engine = BravePageClassifier.detectSearchEngine(task.searchUrl)
        val searchRequest = BraveSearchSessionBridge.createRequest(
            query = task.query,
            searchUrl = task.searchUrl,
            destinationPlatform = task.destinationPlatform,
            visibleToUser = true,
            progressLabel = progressLabel,
            searchEngine = engine
        )
        BraveSearchHostActivity.launchForSearch(context)
        PipelineController.transitionTo(
            stage = PipelineStage.LOADING_RESULTS,
            markPreviousDone = PipelineStage.OPENING_BRAVE_SEARCH
        )
        return awaitSearchWithCaptchaGrace(searchRequest.deferred, engine)
    }

    private suspend fun executeSearchForVerification(
        query: String,
        searchUrl: String,
        destinationPlatform: SocialPlatform?,
        engine: SearchEngine
    ): SearchResultCollection {
        val searchRequest = BraveSearchSessionBridge.createRequest(
            query = query,
            searchUrl = searchUrl,
            destinationPlatform = destinationPlatform,
            visibleToUser = true,
            searchEngine = engine
        )
        BraveSearchSessionBridge.setCaptchaActive(true)
        PipelineController.notifyCaptchaRequired()
        BraveSearchHostActivity.launchForVerification(context, engine)
        return awaitSearchWithCaptchaGrace(searchRequest.deferred, engine)
    }

    private suspend fun awaitSearchWithCaptchaGrace(
        deferred: Deferred<SearchResultCollection>,
        engine: SearchEngine
    ): SearchResultCollection {
        val startMs = System.currentTimeMillis()
        var nonCaptchaElapsedMs = 0L
        var lastTickMs = startMs
        while (!deferred.isCompleted) {
            kotlinx.coroutines.delay(250L)
            val now = System.currentTimeMillis()
            val dt = now - lastTickMs
            lastTickMs = now
            if (!BraveSearchSessionBridge.captchaActive.value) {
                nonCaptchaElapsedMs += dt
            }
            if (nonCaptchaElapsedMs >= SEARCH_TIMEOUT_MS || (now - startMs) >= CAPTCHA_MAX_WAIT_MS) {
                val wasCaptcha = BraveSearchSessionBridge.captchaActive.value
                BraveSearchSessionBridge.cancelActive("${engine.displayName} timed out before results loaded.")
                throw BraveSearchException(
                    message = "${engine.displayName} timed out before search results finished loading.",
                    isCaptchaChallenge = wasCaptcha,
                    recoverableHint = "Check your connection or complete verification faster and retry."
                )
            }
        }
        return deferred.await()
    }

    private fun handlePipelineException(
        e: Exception,
        showForeground: Boolean,
        engine: SearchEngine = PipelineController.state.value.searchEngine
    ) {
        val (title, msg, hint) = when (e) {
            is kotlinx.coroutines.TimeoutCancellationException -> Triple(
                "Request timed out",
                "The AI or ${engine.displayName} step timed out before completing.",
                "Check your connection and retry."
            )
            is AIProviderException -> Triple(
                "${e.provider.shortName} error (${e.code})",
                e.message,
                e.recoverableHint
            )
            is BraveSearchException -> Triple(
                if (e.isCaptchaChallenge) "${engine.displayName} verification needed" else "${engine.displayName} failed",
                e.message,
                e.recoverableHint
            )
            else -> Triple(
                "Workflow failed",
                e.message ?: "Unexpected identification error.",
                "Check your network and provider settings."
            )
        }
        SafeLogger.e(TAG, "$title: $msg")
        PipelineController.reportError(title, msg, hint)
        PipelineNotificationHelper.showStep(context, 5, title, msg, "Error", ongoing = false, failed = true)
        if (showForeground) openProcessingScreen()
    }

    private suspend fun recordHistorySafe(
        personName: String,
        sourcePlatform: SocialPlatform?,
        sourceUsername: String?,
        destinationPlatform: SocialPlatform,
        customPlatformName: String? = null,
        destinationUsername: String?,
        destinationUrl: String?,
        provider: AIProvider,
        extractionLevel: String?,
        confidence: Double,
        outcome: IdentificationOutcome,
        errorSummary: String?,
        thumbnailPath: String?
    ) {
        val destKey = if (destinationPlatform == SocialPlatform.OTHER && !customPlatformName.isNullOrBlank()) {
            "OTHER:$customPlatformName"
        } else {
            destinationPlatform.name
        }
        runCatching {
            historyRepository.record(
                personName = personName,
                sourcePlatform = sourcePlatform ?: SocialPlatform.OTHER,
                sourceUsername = sourceUsername,
                destinationPlatform = destinationPlatform,
                destinationPlatformKey = destKey,
                destinationUsername = destinationUsername,
                destinationUrl = destinationUrl,
                provider = provider.type,
                modelId = provider.modelId,
                extractionLevel = extractionLevel,
                confidence = confidence,
                outcome = outcome,
                errorSummary = errorSummary,
                thumbnailPath = thumbnailPath
            )
        }.onFailure { SafeLogger.w(TAG, "Failed to persist history entry: ${it.message}") }
    }

    private fun openProcessingScreen() {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_NAVIGATE_TO, MainActivity.ROUTE_PROCESSING)
        }
        runCatching { context.startActivity(intent) }
    }

    companion object {
        private const val TAG = "IdentificationPipeline"
        private const val AI_CALL_TIMEOUT_MS = 32_000L
        private const val SEARCH_TIMEOUT_MS = 45_000L
        private const val CAPTCHA_MAX_WAIT_MS = 5 * 60_000L
    }
}
