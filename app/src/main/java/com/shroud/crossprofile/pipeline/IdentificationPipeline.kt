package com.shroud.crossprofile.pipeline

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.shroud.crossprofile.MainActivity
import com.shroud.crossprofile.ai.AIProvider
import com.shroud.crossprofile.ai.AIProviderManager
import com.shroud.crossprofile.ai.JsonExtractionParser
import com.shroud.crossprofile.browser.BraveParallelScraper
import com.shroud.crossprofile.browser.BravePageClassifier
import com.shroud.crossprofile.browser.BraveSearchHostActivity
import com.shroud.crossprofile.browser.BraveSearchSessionBridge
import com.shroud.crossprofile.core.model.AIProviderException
import com.shroud.crossprofile.core.model.BraveSearchException
import com.shroud.crossprofile.core.model.DetectedPerson
import com.shroud.crossprofile.core.model.IdentificationOutcome
import com.shroud.crossprofile.core.model.MultiProfileMatch
import com.shroud.crossprofile.core.model.PipelineStage
import com.shroud.crossprofile.core.model.PipelineUiState
import com.shroud.crossprofile.core.model.SearchEngine
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.model.TriggerSource
import com.shroud.crossprofile.core.preferences.AppPreferences
import com.shroud.crossprofile.core.preferences.UserPreferences
import com.shroud.crossprofile.core.util.ImageUtils
import com.shroud.crossprofile.core.util.SafeLogger
import com.shroud.crossprofile.core.util.SearchQueryBuilder
import com.shroud.crossprofile.core.util.UsernameValidator
import com.shroud.crossprofile.data.repository.HistoryRepository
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
 * Unified CrossProfile pipeline supporting:
 * 1. Normal single-profile mode (FB -> IG or IG -> FB)
 * 2. On-demand Multi-Detection mode (text names + visually recognized famous celebrities):
 *    - 1 name -> directly opens destination app
 *    - 2+ names -> searches each on Brave Search (full-page no-scroll) with pipelined async
 *      AI Call 2 calls, then pops up [MultiResultsBubbleService]!
 * 3. Non-FB/IG ("other app") mode:
 *    - First runs staged on-device ONNX Runtime screening (YuNet -> YOLO11n -> PP-OCRv3 -> NER PER)
 *      to skip AI completely when no face/person/name is present (saving tokens!).
 *    - When screening passes, extracts all names/celebrities and searches BOTH Facebook & Instagram
 *      for each, showing all links in the squircle floating bubble!
 * 4. Dynamic 8-dot Material Expressive progress notifications with Cancel (×) action.
 * 5. Low-resolution screenshot thumbnails saved per Room history entry.
 */
class IdentificationPipeline(
    private val context: Context,
    private val providerManager: AIProviderManager,
    private val platformDetector: SocialPlatformDetector,
    private val preferences: AppPreferences,
    private val historyRepository: HistoryRepository,
    private val screenshotScreener: OnDeviceScreenshotScreener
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
            val isOtherApp = detected == null

            if (isOtherApp) {
                // Non-FB/IG app: run on-device ONNX screening first (if enabled) and collect BOTH FB + IG
                launchOtherAppPipeline(
                    screenshotBytes = screenshotBytes,
                    triggerSource = triggerSource,
                    prefs = prefs
                )
            } else {
                launchSocialAppPipeline(
                    screenshotBytes = screenshotBytes,
                    sourcePlatform = detected,
                    triggerSource = triggerSource,
                    prefs = prefs
                )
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
                // On-device ONNX Runtime screening before spending ANY AI tokens (skip for manual picks)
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
                            SafeLogger.w(TAG, "On-device models missing: ${screening.detail}")
                            PipelineController.reportError(
                                title = "Download on-device models",
                                message = screening.detail,
                                hint = "Open Settings → On-Device Models to install YuNet (0.23 MB) and optional OCR/NER packs, or turn off On-Device Screening."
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

                // For every detected person from an external app, search BOTH Instagram & Facebook
                val targets = multi.people.flatMap { person ->
                    listOf(person to SocialPlatform.INSTAGRAM, person to SocialPlatform.FACEBOOK)
                }
                runMultiTargetSearches(
                    provider = provider,
                    sourcePlatform = null,
                    targets = targets,
                    thumbPath = thumbPath,
                    showForeground = showForeground,
                    forceBubble = true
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
            var provider: AIProvider? = null
            val thumbPath = ImageUtils.saveHistoryThumbnail(context.filesDir, screenshotBytes)

            try {
                provider = providerManager.resolveActiveProvider()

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

                // ---------- STAGE 1: SINGLE vs MULTI DETECTION ----------
                // ALWAYS search BOTH Instagram AND Facebook for every detected person so the
                // bubble never shows only Facebook (or only Instagram) and always includes all
                // possible matching profiles with the top high-confidence match highlighted.
                val detectedPeople: List<DetectedPerson>
                if (multiMode) {
                    val multi = withTimeout(AI_CALL_TIMEOUT_MS) {
                        provider.extractProfilesFromImage(screenshotBytes, sourcePlatform)
                    }
                    if (!multi.isUsable) {
                        val msg = "No recognizable profiles or celebrities found in the screenshot."
                        PipelineController.reportError("No profiles found", msg, "Ensure names or faces are clearly visible.")
                        PipelineNotificationHelper.showStep(context, 2, "No profiles found", msg, "Error", ongoing = false, failed = true)
                        return@launch
                    }
                    detectedPeople = multi.people
                } else {
                    val extraction = withTimeout(AI_CALL_TIMEOUT_MS) {
                        provider.extractProfileFromImage(screenshotBytes, sourcePlatform)
                    }
                    if (!extraction.isUsable) {
                        val msg = "${provider.type.shortName} could not read a ${sourcePlatform.displayName} profile name."
                        recordHistorySafe(
                            extraction.personName, sourcePlatform, extraction.visibleUsername,
                            destinationPlatform, null, null, provider, null,
                            extraction.confidence, IdentificationOutcome.FAILED, msg, thumbPath
                        )
                        PipelineController.reportError("Profile name not identifiable", msg, "Ensure the profile header is clearly visible.")
                        PipelineNotificationHelper.showStep(context, 2, "Name not found", msg, "Error", ongoing = false, failed = true)
                        return@launch
                    }
                    detectedPeople = listOf(
                        DetectedPerson(
                            personName = extraction.personName,
                            visibleUsername = extraction.visibleUsername,
                            sourceHint = extraction.additionalContext,
                            confidence = extraction.confidence
                        )
                    )
                }

                val firstPerson = detectedPeople.first()
                PipelineController.update {
                    it.copy(
                        extractedName = firstPerson.personName,
                        extractedSourceUsername = firstPerson.visibleUsername,
                        extractionConfidence = firstPerson.confidence
                    )
                }

                // Always search BOTH Instagram & Facebook in parallel for every detected person!
                val targets = detectedPeople.flatMap { person ->
                    listOf(person to SocialPlatform.INSTAGRAM, person to SocialPlatform.FACEBOOK)
                }
                runMultiTargetSearches(
                    provider = provider,
                    sourcePlatform = sourcePlatform,
                    targets = targets,
                    thumbPath = thumbPath,
                    showForeground = showForeground,
                    forceBubble = true
                )
                return@launch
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
     * Ultra-fast parallel multi-search runner (target: well under 20 seconds total!):
     * - Runs up to 3 image-blocked headless Brave Search WebViews concurrently via [BraveParallelScraper].
     * - Dispatches AI Call 2 (`identifyDestinationUsername`) immediately inside `async` as each
     *   query finishes scraping so network/AI calls overlap completely!
     */
    private suspend fun runMultiTargetSearches(
        provider: AIProvider,
        sourcePlatform: SocialPlatform?,
        targets: List<Pair<DetectedPerson, SocialPlatform>>,
        thumbPath: String?,
        showForeground: Boolean,
        forceBubble: Boolean
    ) {
        val total = targets.size
        val startMs = System.currentTimeMillis()
        val activeEngine = preferences.current().searchEngine
        val tasks = targets.mapIndexed { idx, (person, destPlatform) ->
            val src = sourcePlatform ?: destPlatform.opposite()
            val query = SearchQueryBuilder.buildQuery(person.personName, src, destPlatform)
            BraveParallelScraper.BatchTask(
                key = "$idx",
                query = query,
                searchUrl = SearchQueryBuilder.buildSearchUrl(query, activeEngine),
                destinationPlatform = destPlatform
            )
        }
        val targetByKey = targets.mapIndexed { idx, pair -> "$idx" to pair }.toMap()

        PipelineController.update {
            it.copy(
                stage = if (showForeground) PipelineStage.OPENING_BRAVE_SEARCH else PipelineStage.LOADING_RESULTS,
                searchEngine = activeEngine,
                searchQuery = tasks.firstOrNull()?.query,
                searchUrl = tasks.firstOrNull()?.searchUrl,
                completedStages = it.completedStages +
                    PipelineStage.DETECTING_PLATFORM +
                    PipelineStage.EXTRACTING_NAME +
                    (if (showForeground) emptySet() else setOf(PipelineStage.OPENING_BRAVE_SEARCH)),
                multiProgressLabel = if (showForeground) {
                    "Opening ${activeEngine.displayName} (0/$total)…"
                } else {
                    "Searching $total profiles in parallel…"
                }
            )
        }
        PipelineNotificationHelper.showStep(
            context = context,
            activeStepIndex = 3,
            title = if (showForeground) activeEngine.displayName else "Fast Multi-Search ($total)",
            detail = if (showForeground) {
                "Opening ${activeEngine.displayName} in foreground…"
            } else {
                "Scraping all ${activeEngine.displayName} pages in parallel…"
            },
            badgeText = "0 / $total",
            ongoing = true
        )

        val aiTasks = mutableListOf<Deferred<List<MultiProfileMatch>>>()
        var finishedCount = 0
        var captchaHit = false
        val pendingCaptchaTasks = mutableListOf<BraveParallelScraper.BatchTask>()

        fun enqueueAiForScrape(
            task: BraveParallelScraper.BatchTask,
            collection: com.shroud.crossprofile.core.model.SearchResultCollection
        ) {
            val pair = targetByKey[task.key] ?: return
            val (person, destPlatform) = pair
            val src = sourcePlatform ?: destPlatform.opposite()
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
                    multiProgressLabel = "Analyzing $finishedCount/$total: ${person.personName} (${destPlatform.shortName})"
                )
            }
            PipelineNotificationHelper.showStep(
                context = context,
                activeStepIndex = 5,
                title = "Analyzing ($finishedCount/$total)",
                detail = "${person.personName} → ${destPlatform.displayName}…",
                badgeText = "$finishedCount / $total",
                ongoing = true
            )
            // Launch AI Call 2 immediately while other WebViews finish scraping!
            aiTasks.add(
                scope.async(Dispatchers.IO) {
                    val idResult = runCatching {
                        withTimeout(AI_CALL_TIMEOUT_MS) {
                            provider.identifyDestinationUsername(
                                personName = person.personName,
                                sourcePlatform = src,
                                destinationPlatform = destPlatform,
                                scrapedSearchResults = collection
                            )
                        }
                    }.getOrNull()

                    val mergedCandidates = if (idResult != null) {
                        JsonExtractionParser.mergeWithSupplementalCandidates(
                            aiResult = idResult,
                            collection = collection,
                            destinationPlatform = destPlatform,
                            maxCandidates = 6
                        )
                    } else {
                        // Even if AI Call 2 timed out, recover genuine profile URLs scraped from search results
                        val fallbackEmpty = com.shroud.crossprofile.core.model.ProfileIdentificationResult(
                            personName = person.personName,
                            sourcePlatform = src,
                            destinationPlatform = destPlatform,
                            destinationUsername = null,
                            confidence = 0.0,
                            isUncertain = true
                        )
                        JsonExtractionParser.mergeWithSupplementalCandidates(
                            aiResult = fallbackEmpty,
                            collection = collection,
                            destinationPlatform = destPlatform,
                            maxCandidates = 6
                        )
                    }

                    val matchList = mergedCandidates.mapIndexedNotNull { idx, cand ->
                        val validated = UsernameValidator.validateAndBuild(cand.username, destPlatform)
                            ?: return@mapIndexedNotNull null
                        MultiProfileMatch(
                            personName = person.personName,
                            destinationPlatform = destPlatform,
                            username = validated.username,
                            canonicalUrl = validated.canonicalUrl,
                            confidence = cand.confidence,
                            reason = cand.reason,
                            isTopMatch = idx == 0 || cand.isHighConfidence
                        )
                    }

                    // Persist the single highest-confidence match per (person, platform) in Room history
                    matchList.firstOrNull()?.let { top ->
                        recordHistorySafe(
                            personName = person.personName,
                            sourcePlatform = src,
                            sourceUsername = person.visibleUsername,
                            destinationPlatform = destPlatform,
                            destinationUsername = top.username,
                            destinationUrl = top.canonicalUrl,
                            provider = provider,
                            extractionLevel = collection.diagnostics.highestLevelSucceeded?.label,
                            confidence = top.confidence,
                            outcome = IdentificationOutcome.SUCCESS,
                            errorSummary = null,
                            thumbnailPath = thumbPath
                        )
                    }
                    matchList
                }
            )
        }

        if (showForeground) {
            // Foreground pipeline mode: open the visible BraveSearchHostActivity directly for each
            // query using the user's selected search engine (Google Search or Brave Search)!
            var userCancelled = false
            for ((idx, task) in tasks.withIndex()) {
                if (userCancelled) break
                val label = "${idx + 1}/$total"
                PipelineController.update {
                    it.copy(
                        stage = PipelineStage.OPENING_BRAVE_SEARCH,
                        searchEngine = activeEngine,
                        searchQuery = task.query,
                        searchUrl = task.searchUrl,
                        multiProgressLabel = "Searching $label on ${activeEngine.displayName}…"
                    )
                }
                val collection = runCatching {
                    executeForegroundSearch(task, label)
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    SafeLogger.w(TAG, "Foreground search failed for '${task.query}': ${err.message}")
                    if (err is BraveSearchException && (
                            err.isCaptchaChallenge ||
                                err.message.contains("cancelled", ignoreCase = true) ||
                                err.message.contains("closed", ignoreCase = true)
                            )
                    ) {
                        if (err.isCaptchaChallenge) captchaHit = true
                        userCancelled = true
                    }
                }.getOrNull()

                finishedCount++
                if (collection != null) {
                    enqueueAiForScrape(task, collection)
                }
            }
        } else {
            BraveParallelScraper.scrapeBatch(context, tasks) { outcome ->
                when (outcome) {
                    is BraveParallelScraper.TaskOutcome.Success -> {
                        finishedCount++
                        enqueueAiForScrape(outcome.task, outcome.collection)
                    }
                    is BraveParallelScraper.TaskOutcome.Captcha -> {
                        captchaHit = true
                        pendingCaptchaTasks.add(outcome.task)
                        SafeLogger.w(TAG, "Parallel scrape hit CAPTCHA on '${outcome.task.query}': ${outcome.reason}")
                    }
                    is BraveParallelScraper.TaskOutcome.Failed -> {
                        finishedCount++
                        SafeLogger.w(TAG, "Parallel scrape failed on '${outcome.task.query}': ${outcome.reason}")
                    }
                }
            }

            // ALWAYS open the foreground search browser when ANY query hits bot/CAPTCHA verification
            // (even if "Show full pipeline in foreground" is turned OFF). After the user verifies once,
            // the browser scrapes that results page, closes immediately, and remaining queries retry
            // silently in parallel in the background reusing the verified WebView cookie.
            var userCancelledVerification = false
            var guard = 0
            while (pendingCaptchaTasks.isNotEmpty() && !userCancelledVerification && guard < total) {
                guard++
                val verifyTask = pendingCaptchaTasks.removeAt(0)
                val verifyPerson = targetByKey[verifyTask.key]?.first?.personName ?: verifyTask.query
                PipelineNotificationHelper.showStep(
                    context = context,
                    activeStepIndex = 3,
                    title = "${activeEngine.shortName} verification needed",
                    detail = "Complete verification to continue \"$verifyPerson\"…",
                    badgeText = "Verify",
                    ongoing = true
                )
                val verifiedCollection = runCatching {
                    executeSearchForVerification(
                        query = verifyTask.query,
                        searchUrl = verifyTask.searchUrl,
                        destinationPlatform = verifyTask.destinationPlatform,
                        engine = activeEngine
                    )
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    SafeLogger.w(TAG, "Foreground verification did not complete for '${verifyTask.query}': ${err.message}")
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
                if (verifiedCollection != null) {
                    enqueueAiForScrape(verifyTask, verifiedCollection)
                }

                if (pendingCaptchaTasks.isNotEmpty() && !userCancelledVerification) {
                    val retryBatch = pendingCaptchaTasks.toList()
                    pendingCaptchaTasks.clear()
                    BraveParallelScraper.scrapeBatch(context, retryBatch) { outcome ->
                        when (outcome) {
                            is BraveParallelScraper.TaskOutcome.Success -> {
                                finishedCount++
                                enqueueAiForScrape(outcome.task, outcome.collection)
                            }
                            is BraveParallelScraper.TaskOutcome.Captcha -> {
                                captchaHit = true
                                pendingCaptchaTasks.add(outcome.task)
                            }
                            is BraveParallelScraper.TaskOutcome.Failed -> {
                                finishedCount++
                                SafeLogger.w(TAG, "Retry scrape failed on '${outcome.task.query}': ${outcome.reason}")
                            }
                        }
                    }
                }
            }
        }

        PipelineController.update {
            it.copy(
                stage = PipelineStage.IDENTIFYING_USERNAME,
                completedStages = it.completedStages + PipelineStage.SENDING_TO_AI
            )
        }

        val scrapedMatches = aiTasks.awaitAll().flatten().toMutableList()

        // Ensure a visible username directly seen on the source profile (e.g., Facebook screen)
        // is always preserved cleanly if Brave didn't already include it for that platform.
        if (sourcePlatform != null) {
            targets.map { it.first }.distinctBy { it.personName.lowercase() }.forEach { person ->
                val rawSourceUser = person.visibleUsername ?: return@forEach
                val validated = UsernameValidator.validateAndBuild(rawSourceUser, sourcePlatform) ?: return@forEach
                val alreadyExists = scrapedMatches.any {
                    it.personName.equals(person.personName, ignoreCase = true) &&
                        it.destinationPlatform == sourcePlatform &&
                        it.username.equals(validated.username, ignoreCase = true)
                }
                if (!alreadyExists) {
                    val hasOtherForPlatform = scrapedMatches.any {
                        it.personName.equals(person.personName, ignoreCase = true) &&
                            it.destinationPlatform == sourcePlatform
                    }
                    scrapedMatches.add(
                        MultiProfileMatch(
                            personName = person.personName,
                            destinationPlatform = sourcePlatform,
                            username = validated.username,
                            canonicalUrl = validated.canonicalUrl,
                            confidence = 0.96,
                            reason = "Visible on ${sourcePlatform.displayName} screen",
                            isTopMatch = !hasOtherForPlatform
                        )
                    )
                }
            }
        }

        // Normalize strictly: per (personName, destinationPlatform), keep top match first with EXACTLY one isTopMatch = true
        val matches = scrapedMatches
            .groupBy { it.personName.lowercase() to it.destinationPlatform }
            .values
            .flatMap { group ->
                val deduped = group.distinctBy { it.username.lowercase() }
                    .sortedWith(compareByDescending<MultiProfileMatch> { it.isTopMatch }.thenByDescending { it.confidence })
                deduped.mapIndexed { idx, m -> m.copy(isTopMatch = idx == 0) }
            }

        SafeLogger.i(TAG, "Multi-detection finished: ${matches.size} matches in ${System.currentTimeMillis() - startMs} ms")

        if (matches.isEmpty()) {
            val msg = if (captchaHit) {
                "${activeEngine.displayName} verification was cancelled or did not complete. Retry to verify in the browser."
            } else {
                "No verified Facebook or Instagram profiles could be matched for the detected names."
            }
            PipelineController.reportError(
                if (captchaHit) "${activeEngine.shortName} verification required" else "No matches found",
                msg,
                "Try again once verified or capture a clearer screenshot."
            )
            PipelineNotificationHelper.showStep(context, 7, "No matches found", msg, "Done", ongoing = false, failed = true)
            return
        }

        val primaryMatch = sourcePlatform?.opposite()?.let { preferredDest ->
            matches.filter { it.destinationPlatform == preferredDest && it.isTopMatch }
                .maxByOrNull { it.confidence }
        } ?: matches.filter { it.isTopMatch }.maxByOrNull { it.confidence }
            ?: matches.firstOrNull()

        PipelineController.update {
            it.copy(
                isRunning = false,
                stage = PipelineStage.COMPLETED,
                completedStages = PipelineStage.entries.filter { s -> s.stepIndex in 1..10 }.toSet(),
                searchEngine = activeEngine,
                identifiedUsername = primaryMatch?.username,
                destinationPlatform = primaryMatch?.destinationPlatform ?: it.destinationPlatform,
                destinationUrl = primaryMatch?.canonicalUrl,
                identificationConfidence = primaryMatch?.confidence,
                identificationReason = primaryMatch?.reason,
                multiMatches = matches,
                multiProgressLabel = null,
                finishedAtMs = System.currentTimeMillis()
            )
        }

        if (!forceBubble && matches.size == 1) {
            val only = matches.first()
            val target = UsernameValidator.validateAndBuild(only.username, only.destinationPlatform)
            if (target != null) {
                val customPkg = preferences.current().customPackageFor(only.destinationPlatform)
                ProfileLauncher.launch(context, target, customPackageName = customPkg)
            }
        } else {
            if (showForeground) openProcessingScreen()
            if (Settings.canDrawOverlays(context)) {
                MultiResultsBubbleService.show(context, matches)
            } else if (!showForeground) {
                openProcessingScreen()
            }
        }

        val personCount = matches.map { it.personName.lowercase() }.distinct().size
        PipelineNotificationHelper.showStep(
            context = context,
            activeStepIndex = 7,
            title = "Found $personCount ${if (personCount == 1) "person" else "people"}",
            detail = if (Settings.canDrawOverlays(context)) {
                "Tap the floating squircle bubble to open profiles."
            } else {
                "Tap to view discovered Facebook & Instagram links."
            },
            badgeText = "${matches.size} links",
            ongoing = false,
            allComplete = true
        )
    }

    /**
     * Launches the visible [BraveSearchHostActivity] for foreground pipeline mode using the
     * user's selected search engine (Google Search or Brave Search).
     */
    private suspend fun executeForegroundSearch(
        task: BraveParallelScraper.BatchTask,
        progressLabel: String
    ): com.shroud.crossprofile.core.model.SearchResultCollection {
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

    /**
     * Always opens [BraveSearchHostActivity] directly in the foreground so the user can complete
     * bot/CAPTCHA verification even when "Show full pipeline in foreground" is OFF.
     */
    private suspend fun executeSearchForVerification(
        query: String,
        searchUrl: String,
        destinationPlatform: SocialPlatform,
        engine: SearchEngine
    ): com.shroud.crossprofile.core.model.SearchResultCollection {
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

    /**
     * Awaits search results with a normal 45 s timeout that PAUSES while the user is
     * actively solving a bot/CAPTCHA check in [BraveSearchHostActivity] (capped at 5 minutes).
     */
    private suspend fun awaitSearchWithCaptchaGrace(
        deferred: Deferred<com.shroud.crossprofile.core.model.SearchResultCollection>,
        engine: SearchEngine
    ): com.shroud.crossprofile.core.model.SearchResultCollection {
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
        sourcePlatform: SocialPlatform,
        sourceUsername: String?,
        destinationPlatform: SocialPlatform,
        destinationUsername: String?,
        destinationUrl: String?,
        provider: AIProvider,
        extractionLevel: String?,
        confidence: Double,
        outcome: IdentificationOutcome,
        errorSummary: String?,
        thumbnailPath: String?
    ) {
        runCatching {
            historyRepository.record(
                personName = personName,
                sourcePlatform = sourcePlatform,
                sourceUsername = sourceUsername,
                destinationPlatform = destinationPlatform,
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
        private const val AI_CALL_TIMEOUT_MS = 30_000L
        private const val SEARCH_TIMEOUT_MS = 45_000L
        private const val CAPTCHA_MAX_WAIT_MS = 5 * 60_000L
    }
}
