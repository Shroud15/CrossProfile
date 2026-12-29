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
import com.shroud.crossprofile.core.model.PersonBranchState
import com.shroud.crossprofile.core.model.PersonBranchStatus
import com.shroud.crossprofile.core.model.PipelineSnapshot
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
import java.util.concurrent.atomic.AtomicInteger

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

    private fun updatePersonBranch(
        branchId: String,
        transform: (PersonBranchState) -> PersonBranchState
    ) {
        PipelineController.update { current ->
            val updated = current.personBranches.map { b ->
                if (b.id == branchId) transform(b) else b
            }
            current.copy(personBranches = updated)
        }
    }

    /**
     * Executes Tool 1 (Wikidata) + Tool 2 (Native Kotlin Username Pivot & Link-in-Bio Crawler) FIRST
     * in concurrent waves of [PERSON_BATCH_SIZE] (6 at a time, unlimited total people!).
     *
     * Strict branching: any person resolved by Tool 1 + Tool 2 BYPASSES Google/Brave completely.
     * ONLY people whose OSINT resolution returns insufficient matches are routed to the fallback
     * search + global AI Call 2 branch.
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
        val fallbackStageSet = setOf(
            PipelineStage.OPENING_BRAVE_SEARCH,
            PipelineStage.LOADING_RESULTS,
            PipelineStage.SCRAPING_CONTENT,
            PipelineStage.SENDING_TO_AI
        )

        val indexedPeople = people.mapIndexed { idx, person ->
            IndexedPerson(
                branchId = "$idx:${person.personName.lowercase()}",
                index = idx,
                batchIndex = idx / PERSON_BATCH_SIZE,
                person = person
            )
        }
        val waves = indexedPeople.chunked(PERSON_BATCH_SIZE)
        val initialBranches = indexedPeople.map { ip ->
            PersonBranchState(
                id = ip.branchId,
                index = ip.index,
                batchIndex = ip.batchIndex,
                personName = ip.person.personName,
                visibleUsername = ip.person.visibleUsername,
                status = PersonBranchStatus.QUEUED,
                detail = if (waves.size > 1) "Wave ${ip.batchIndex + 1} queued" else "Queued…"
            )
        }

        PipelineController.update {
            it.copy(
                extractedName = firstPerson.personName,
                extractedSourceUsername = firstPerson.visibleUsername,
                extractionConfidence = firstPerson.confidence,
                completedStages = it.completedStages + PipelineStage.DETECTING_PLATFORM + PipelineStage.EXTRACTING_NAME,
                skippedStages = emptySet(),
                stage = PipelineStage.QUERYING_WIKIDATA,
                wikidataMatchCount = 0,
                wikidataStatus = "Querying Wikidata for ${people.size} ${if (people.size == 1) "person" else "people"}…",
                pivotMatchCount = 0,
                pivotStatus = "Queued after Wikidata…",
                personBranches = initialBranches,
                currentBatchIndex = 0,
                totalBatches = waves.size,
                batchSize = PERSON_BATCH_SIZE,
                multiProgressLabel = if (waves.size > 1) {
                    "Wave 1/${waves.size} • Querying OSINT (${people.size} people total)…"
                } else {
                    "Tool 1 • Querying Wikidata Knowledge Graph (${people.size})…"
                }
            )
        }
        PipelineNotificationHelper.showStep(
            context = context,
            activeStepIndex = 3,
            title = "Tool 1 • Wikidata OSINT",
            detail = "Looking up ${people.joinToString { p -> p.personName }.take(60)}…",
            badgeText = "Wikidata",
            ongoing = true
        )

        val allMatches = mutableListOf<MultiProfileMatch>()
        var anyWikidata = false
        var anyPivot = false
        var anyFallbackUsed = false
        var captchaHit = false
        val totalWikiMatches = AtomicInteger(0)
        val totalPivotMatches = AtomicInteger(0)
        val totalWikiDone = AtomicInteger(0)

        for ((waveIdx, wave) in waves.withIndex()) {
            val waveLabel = if (waves.size > 1) "Wave ${waveIdx + 1}/${waves.size} • " else ""
            PipelineController.update { current ->
                val waveIds = wave.map { it.branchId }.toSet()
                current.copy(
                    currentBatchIndex = waveIdx,
                    stage = PipelineStage.QUERYING_WIKIDATA,
                    multiProgressLabel = "${waveLabel}Tool 1 • Checking Wikidata (${wave.size} concurrent)…",
                    personBranches = current.personBranches.map { b ->
                        if (b.id in waveIds) {
                            b.copy(status = PersonBranchStatus.OSINT_WIKIDATA, detail = "Checking Wikidata…")
                        } else b
                    }
                )
            }

            // -------- PHASE 1 (THIS WAVE): CONCURRENT PRIMARY OSINT (Tool 1 + Tool 2) --------
            val pivotStartedInWave = AtomicInteger(0)
            val waveResolutions: List<Pair<IndexedPerson, GlobalOsintResolver.PersonResolution>> = wave.map { ip ->
                scope.async(Dispatchers.IO) {
                    val res = osintResolver.resolvePerson(
                        person = ip.person,
                        sourcePlatform = sourcePlatform,
                        multiMode = multiMode,
                        onWikidataDone = { _, count ->
                            val wTotal = totalWikiMatches.addAndGet(count)
                            val doneCount = totalWikiDone.incrementAndGet()
                            val wStatus = if (wTotal > 0) {
                                "$wTotal official handle${if (wTotal == 1) "" else "s"} found"
                            } else {
                                "No Wikidata entity matched"
                            }
                            updatePersonBranch(ip.branchId) { b ->
                                b.copy(
                                    wikidataHits = count,
                                    status = PersonBranchStatus.OSINT_PIVOT,
                                    detail = if (count > 0) {
                                        "Wikidata: $count • Pivoting handles…"
                                    } else {
                                        "No Wikidata hit • Pivoting handles…"
                                    }
                                )
                            }
                            PipelineController.update { current ->
                                current.copy(
                                    wikidataMatchCount = wTotal,
                                    wikidataStatus = wStatus,
                                    completedStages = if (doneCount >= people.size) {
                                        current.completedStages + PipelineStage.QUERYING_WIKIDATA
                                    } else current.completedStages
                                )
                            }
                        },
                        onPivotStarted = { seedHandle, siteCount ->
                            val pDetail = when {
                                !seedHandle.isNullOrBlank() && siteCount > 0 ->
                                    "Pivoting @$seedHandle & $siteCount site(s)…"
                                !seedHandle.isNullOrBlank() ->
                                    "Pivoting @$seedHandle across platforms…"
                                siteCount > 0 ->
                                    "Crawling $siteCount official link-in-bio page(s)…"
                                else ->
                                    "No seed handle — checking…"
                            }
                            updatePersonBranch(ip.branchId) { b ->
                                b.copy(status = PersonBranchStatus.OSINT_PIVOT, detail = pDetail)
                            }
                            if (pivotStartedInWave.incrementAndGet() == 1) {
                                PipelineController.update { current ->
                                    current.copy(
                                        stage = PipelineStage.RUNNING_USERNAME_PIVOT,
                                        pivotStatus = pDetail,
                                        multiProgressLabel = "${waveLabel}Tool 2 • Username Pivot & Link-in-Bio…"
                                    )
                                }
                                PipelineNotificationHelper.showStep(
                                    context = context,
                                    activeStepIndex = 3,
                                    title = "Tool 2 • Username Pivot & Link-in-Bio",
                                    detail = pDetail,
                                    badgeText = "Pivot",
                                    ongoing = true
                                )
                            }
                        },
                        onPivotDone = { count ->
                            val pTotal = totalPivotMatches.addAndGet(count)
                            val pStatus = if (pTotal > 0) {
                                "$pTotal match${if (pTotal == 1) "" else "es"} via pivot/link-in-bio"
                            } else {
                                "No extra pivot matches"
                            }
                            updatePersonBranch(ip.branchId) { b -> b.copy(pivotHits = count) }
                            PipelineController.update { current ->
                                current.copy(pivotMatchCount = pTotal, pivotStatus = pStatus)
                            }
                        }
                    )

                    if (!res.needsFallbackSearch) {
                        updatePersonBranch(ip.branchId) { b ->
                            b.copy(
                                status = PersonBranchStatus.OSINT_DONE,
                                totalMatches = res.matches.size,
                                tookFallbackPath = false,
                                detail = "Resolved via OSINT (${res.matches.size} links) — search bypassed"
                            )
                        }
                    } else {
                        updatePersonBranch(ip.branchId) { b ->
                            b.copy(
                                status = PersonBranchStatus.REROUTING_TO_FALLBACK,
                                totalMatches = res.matches.size,
                                tookFallbackPath = true,
                                detail = "OSINT miss → routing to ${activeEngine.displayName}"
                            )
                        }
                    }
                    ip to res
                }
            }.awaitAll()

            val waveFallbackEntries = mutableListOf<IndexedPerson>()
            val existingMatchCountsByBranch = mutableMapOf<String, Int>()
            for ((ip, res) in waveResolutions) {
                if (res.usedWikidata) anyWikidata = true
                if (res.usedPivot) anyPivot = true
                allMatches.addAll(res.matches)
                existingMatchCountsByBranch[ip.branchId] = res.matches.size
                if (res.needsFallbackSearch) {
                    waveFallbackEntries.add(ip)
                }
            }

            // -------- PHASE 2 (THIS WAVE): STRICT FALLBACK ONLY FOR OSINT MISSES --------
            if (waveFallbackEntries.isNotEmpty()) {
                anyFallbackUsed = true
                val fallbackMatches = runFallbackWebSearch(
                    provider = provider,
                    sourcePlatform = sourcePlatform,
                    entries = waveFallbackEntries,
                    existingMatchCounts = existingMatchCountsByBranch,
                    activeEngine = activeEngine,
                    showForeground = showForeground,
                    waveLabel = waveLabel,
                    onCaptcha = { captchaHit = true }
                )
                allMatches.addAll(fallbackMatches)
            } else {
                SafeLogger.i(TAG, "${waveLabel}Bypassed Brave/Google Search & AI Call 2 — OSINT satisfied all targets!")
            }

            // Stream cumulative matches after each wave so large batches stay responsive
            val snapshotMatches = GlobalOsintResolver.normalizeAndDedupeMatches(allMatches)
            PipelineController.update { current ->
                current.copy(multiMatches = snapshotMatches)
            }
        }

        val finalWikiCount = totalWikiMatches.get()
        val finalPivotCount = totalPivotMatches.get()
        PipelineController.update { current ->
            current.copy(
                completedStages = current.completedStages +
                    PipelineStage.QUERYING_WIKIDATA +
                    PipelineStage.RUNNING_USERNAME_PIVOT,
                wikidataMatchCount = finalWikiCount,
                wikidataStatus = if (finalWikiCount > 0) {
                    "$finalWikiCount official handle${if (finalWikiCount == 1) "" else "s"} found"
                } else {
                    "No Wikidata entity matched"
                },
                pivotMatchCount = finalPivotCount,
                pivotStatus = if (finalPivotCount > 0) {
                    "$finalPivotCount match${if (finalPivotCount == 1) "" else "es"} via pivot/link-in-bio"
                } else {
                    "No extra pivot matches"
                },
                skippedStages = if (anyFallbackUsed) emptySet() else fallbackStageSet,
                stage = if (!anyFallbackUsed) PipelineStage.IDENTIFYING_USERNAME else current.stage,
                multiProgressLabel = if (!anyFallbackUsed) {
                    "Resolved via OSINT — bypassed ${activeEngine.displayName} fallback"
                } else {
                    current.multiProgressLabel
                }
            )
        }

        val usedFallbackSearch = anyFallbackUsed
        SafeLogger.i(
            TAG,
            "All ${waves.size} wave(s) finished in ${System.currentTimeMillis() - startMs} ms: " +
                "matches=${allMatches.size}, wikidata=$anyWikidata, pivot=$anyPivot, fallbackUsed=$usedFallbackSearch"
        )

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
            val failedSnapshot = runCatching { PipelineSnapshot.toJson(PipelineController.state.value) }.getOrNull()
            recordHistorySafe(
                personName = if (people.size <= 1) firstPerson.personName else "${firstPerson.personName} + ${people.size - 1} more",
                sourcePlatform = sourcePlatform,
                sourceUsername = firstPerson.visibleUsername,
                destinationPlatform = sourcePlatform?.takeIf { it.isCoreSwapPlatform }?.opposite() ?: SocialPlatform.OTHER,
                destinationUsername = null,
                destinationUrl = null,
                provider = provider,
                extractionLevel = sourceSummary,
                confidence = 0.0,
                outcome = IdentificationOutcome.FAILED,
                errorSummary = msg,
                thumbnailPath = thumbPath,
                pipelineSnapshotJson = failedSnapshot
            )
            PipelineNotificationHelper.showStep(context, 7, "No matches found", msg, "Done", ongoing = false, failed = true)
            return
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
                    add(PipelineStage.QUERYING_WIKIDATA)
                    add(PipelineStage.RUNNING_USERNAME_PIVOT)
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
                skippedStages = if (usedFallbackSearch) emptySet() else fallbackStageSet,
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

        // Persist EXACTLY ONE History record per screenshot run with the full pipeline snapshot
        val finalSnapshotJson = runCatching { PipelineSnapshot.toJson(PipelineController.state.value) }.getOrNull()
        val distinctPeople = matches.map { it.personName }.distinct()
        val summaryPersonName = when {
            distinctPeople.isEmpty() -> firstPerson.personName
            distinctPeople.size == 1 -> distinctPeople.first()
            else -> "${distinctPeople.first()} + ${distinctPeople.size - 1} more"
        }
        val primaryPersonObj = people.firstOrNull {
            it.personName.equals(primaryMatch.personName, ignoreCase = true)
        } ?: firstPerson
        recordHistorySafe(
            personName = summaryPersonName,
            sourcePlatform = sourcePlatform,
            sourceUsername = primaryPersonObj.visibleUsername,
            destinationPlatform = primaryMatch.destinationPlatform,
            customPlatformName = primaryMatch.customPlatformName,
            destinationUsername = primaryMatch.username,
            destinationUrl = primaryMatch.canonicalUrl,
            provider = provider,
            extractionLevel = sourceSummary,
            confidence = primaryMatch.confidence,
            outcome = IdentificationOutcome.SUCCESS,
            errorSummary = null,
            thumbnailPath = thumbPath,
            pipelineSnapshotJson = finalSnapshotJson
        )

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

    private data class IndexedPerson(
        val branchId: String,
        val index: Int,
        val batchIndex: Int,
        val person: DetectedPerson
    )

    /**
     * Runs ONE global multi-platform search query per person needing fallback (Google or Brave),
     * then sends the scraped webpage data to AI Call 2 (`identifyAllSocialProfiles`) with a
     * global system prompt extracting ALL platforms worldwide.
     * Updates each person's branch node live as it moves from Web Search -> AI Call 2 -> Done/Failed.
     */
    private suspend fun runFallbackWebSearch(
        provider: AIProvider,
        sourcePlatform: SocialPlatform?,
        entries: List<IndexedPerson>,
        existingMatchCounts: Map<String, Int>,
        activeEngine: SearchEngine,
        showForeground: Boolean,
        waveLabel: String,
        onCaptcha: () -> Unit
    ): List<MultiProfileMatch> {
        val total = entries.size
        val tasks = entries.mapIndexed { idx, ip ->
            val query = SearchQueryBuilder.buildAllSocialsQuery(ip.person.personName, ip.person.visibleUsername)
            BraveParallelScraper.BatchTask(
                key = "$idx",
                query = query,
                searchUrl = SearchQueryBuilder.buildSearchUrl(query, activeEngine),
                destinationPlatform = null
            )
        }
        val entryByKey = entries.mapIndexed { idx, ip -> "$idx" to ip }.toMap()

        entries.forEach { ip ->
            updatePersonBranch(ip.branchId) { b ->
                b.copy(
                    status = PersonBranchStatus.FALLBACK_SEARCHING,
                    tookFallbackPath = true,
                    detail = "Searching ${activeEngine.displayName}…"
                )
            }
        }

        PipelineController.update {
            it.copy(
                stage = if (showForeground) PipelineStage.OPENING_BRAVE_SEARCH else PipelineStage.LOADING_RESULTS,
                searchEngine = activeEngine,
                searchQuery = tasks.firstOrNull()?.query,
                searchUrl = tasks.firstOrNull()?.searchUrl,
                completedStages = it.completedStages +
                    (if (showForeground) emptySet() else setOf(PipelineStage.OPENING_BRAVE_SEARCH)),
                multiProgressLabel = "${waveLabel}Fallback: searching $total via ${activeEngine.displayName}…"
            )
        }
        PipelineNotificationHelper.showStep(
            context = context,
            activeStepIndex = 4,
            title = "Fallback • ${activeEngine.displayName}",
            detail = "OSINT incomplete for $total — searching all platforms…",
            badgeText = "0 / $total",
            ongoing = true
        )

        val aiTasks = mutableListOf<Deferred<List<MultiProfileMatch>>>()
        var finishedCount = 0
        val pendingCaptchaTasks = mutableListOf<BraveParallelScraper.BatchTask>()

        fun markFallbackFailed(taskKey: String, reason: String) {
            val ip = entryByKey[taskKey] ?: return
            val existing = existingMatchCounts[ip.branchId] ?: 0
            updatePersonBranch(ip.branchId) { b ->
                b.copy(
                    status = if (existing > 0) PersonBranchStatus.FALLBACK_DONE else PersonBranchStatus.FAILED,
                    totalMatches = existing,
                    detail = reason
                )
            }
        }

        fun enqueueGlobalAi(task: BraveParallelScraper.BatchTask, collection: SearchResultCollection) {
            val ip = entryByKey[task.key] ?: return
            val person = ip.person
            updatePersonBranch(ip.branchId) { b ->
                b.copy(
                    status = PersonBranchStatus.FALLBACK_AI,
                    tookFallbackPath = true,
                    detail = "AI Call 2 extracting global handles…"
                )
            }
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
                    multiProgressLabel = "${waveLabel}Fallback AI ($finishedCount/$total): ${person.personName}…"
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

                    val found = JsonExtractionParser.mergeWithGlobalSupplementalCandidates(
                        aiResult = globalResult,
                        collection = collection,
                        maxTotal = 24
                    )
                    val combined = (existingMatchCounts[ip.branchId] ?: 0) + found.size
                    updatePersonBranch(ip.branchId) { b ->
                        b.copy(
                            status = if (combined > 0) PersonBranchStatus.FALLBACK_DONE else PersonBranchStatus.FAILED,
                            fallbackHits = found.size,
                            totalMatches = combined,
                            detail = if (found.isNotEmpty()) {
                                "${activeEngine.shortName} + AI found ${found.size} link(s)"
                            } else if (combined > 0) {
                                "Kept $combined prior OSINT match(es)"
                            } else {
                                "No matches found"
                            }
                        )
                    }
                    found
                }
            )
        }

        if (showForeground) {
            var userCancelled = false
            for ((idx, task) in tasks.withIndex()) {
                if (userCancelled) {
                    markFallbackFailed(task.key, "Fallback cancelled")
                    continue
                }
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
                else markFallbackFailed(task.key, "Search returned no results")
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
                        markFallbackFailed(outcome.task.key, "Scrape failed: ${outcome.reason.take(40)}")
                        SafeLogger.w(TAG, "Background fallback scrape failed on '${outcome.task.query}': ${outcome.reason}")
                    }
                }
            }

            var userCancelledVerification = false
            var guard = 0
            while (pendingCaptchaTasks.isNotEmpty() && !userCancelledVerification && guard < total) {
                guard++
                val verifyTask = pendingCaptchaTasks.removeAt(0)
                val verifyPerson = entryByKey[verifyTask.key]?.person?.personName ?: verifyTask.query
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
                else markFallbackFailed(verifyTask.key, "Verification cancelled")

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
                                markFallbackFailed(outcome.task.key, "Retry failed")
                            }
                        }
                    }
                }
            }
            pendingCaptchaTasks.forEach { markFallbackFailed(it.key, "Verification skipped") }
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
        thumbnailPath: String?,
        pipelineSnapshotJson: String? = null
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
                thumbnailPath = thumbnailPath,
                pipelineSnapshotJson = pipelineSnapshotJson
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
        private const val PERSON_BATCH_SIZE = 6
        private const val AI_CALL_TIMEOUT_MS = 32_000L
        private const val SEARCH_TIMEOUT_MS = 45_000L
        private const val CAPTCHA_MAX_WAIT_MS = 5 * 60_000L
    }
}
