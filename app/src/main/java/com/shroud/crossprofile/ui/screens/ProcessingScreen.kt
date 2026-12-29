package com.shroud.crossprofile.ui.screens

import com.shroud.crossprofile.ui.components.CrossProfileIcons

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.browser.BraveSearchHostActivity
import com.shroud.crossprofile.core.model.PipelineStage
import com.shroud.crossprofile.core.model.PipelineUiState
import com.shroud.crossprofile.core.preferences.UserPreferences
import com.shroud.crossprofile.core.util.ImageUtils
import com.shroud.crossprofile.core.util.UsernameValidator
import com.shroud.crossprofile.pipeline.PipelineController
import com.shroud.crossprofile.platform.ProfileLauncher
import com.shroud.crossprofile.ui.components.DirectionBadge
import com.shroud.crossprofile.ui.components.DynamicPipelineFlowCard
import com.shroud.crossprofile.ui.components.ExpressiveSectionHeader
import com.shroud.crossprofile.ui.components.StageStatusDot
import com.shroud.crossprofile.ui.components.StatusPill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val ORDERED_STAGES = listOf(
    PipelineStage.CAPTURING_SCREEN,
    PipelineStage.DETECTING_PLATFORM,
    PipelineStage.EXTRACTING_NAME,
    PipelineStage.QUERYING_WIKIDATA,
    PipelineStage.RUNNING_USERNAME_PIVOT,
    PipelineStage.OPENING_BRAVE_SEARCH,
    PipelineStage.LOADING_RESULTS,
    PipelineStage.SCRAPING_CONTENT,
    PipelineStage.SENDING_TO_AI,
    PipelineStage.IDENTIFYING_USERNAME,
    PipelineStage.VALIDATING_DESTINATION,
    PipelineStage.OPENING_PROFILE
)

@Composable
fun ProcessingScreen(
    app: CrossProfileApp,
    onBack: () -> Unit
) {
    val state by PipelineController.state.collectAsState()
    val prefs by app.preferences.preferencesFlow.collectAsState(initial = UserPreferences())
    PipelineDetailContent(
        app = app,
        state = state,
        prefs = prefs,
        title = "Identification Pipeline",
        thumbnailPath = null,
        onOpenScreenshot = null,
        onDeleteHistory = null,
        onBack = onBack
    )
}

/**
 * Shared full Pipeline detail view rendered identically for both:
 * - Live foreground pipeline execution (`ProcessingScreen`)
 * - Saved History runs opened from the History tab (`HistoryScreen`)
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PipelineDetailContent(
    app: CrossProfileApp,
    state: PipelineUiState,
    prefs: UserPreferences,
    title: String = "Identification Pipeline",
    thumbnailPath: String? = null,
    onOpenScreenshot: (() -> Unit)? = null,
    onDeleteHistory: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val engine = state.searchEngine
    val isHistoryView = onDeleteHistory != null

    val previewBitmap by produceState<ImageBitmap?>(initialValue = null, thumbnailPath) {
        value = withContext(Dispatchers.IO) {
            thumbnailPath?.takeIf { it.isNotBlank() }?.let { path ->
                ImageUtils.decodeSampledBitmap(path, maxDimension = 720)?.asImageBitmap()
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Spacer(Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    val meta = buildString {
                        state.activeProvider?.let { append("${it.shortName}") }
                        state.activeModelId?.let { append(" • $it") }
                        state.triggerSource?.let {
                            if (isNotEmpty()) append(" • ")
                            append(it.label)
                        }
                    }
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (state.sourcePlatform != null && state.destinationPlatform != null) {
                    DirectionBadge(
                        sourceShort = state.sourcePlatform!!.shortName,
                        destinationShort = state.destinationPlatform!!.shortName
                    )
                }
                if (onDeleteHistory != null) {
                    IconButton(onClick = onDeleteHistory) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = "Delete saved run",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        // Optional saved screenshot preview (History mode — tap for full-screen pinch-to-zoom)
        val loadedPreview = previewBitmap
        if (loadedPreview != null && onOpenScreenshot != null) {
            item {
                Card(
                    onClick = onOpenScreenshot,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = loadedPreview,
                            contentDescription = "Saved screenshot preview. Tap for full screen.",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = Color.Black.copy(alpha = 0.65f),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    CrossProfileIcons.ImageSearch,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Tap for full screen",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        // Expressive status hero card (no fabricated percentages)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(
                    containerColor = when (state.stage) {
                        PipelineStage.COMPLETED -> MaterialTheme.colorScheme.secondaryContainer
                        PipelineStage.FAILED -> MaterialTheme.colorScheme.errorContainer
                        PipelineStage.AWAITING_USER_CAPTCHA -> MaterialTheme.colorScheme.tertiaryContainer
                        else -> MaterialTheme.colorScheme.primaryContainer
                    }
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    when {
                        state.isRunning -> {
                            ContainedLoadingIndicator(modifier = Modifier.size(64.dp))
                        }
                        state.stage == PipelineStage.COMPLETED -> {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(56.dp)
                            )
                        }
                        state.stage == PipelineStage.AWAITING_USER_CAPTCHA -> {
                            Icon(
                                CrossProfileIcons.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(56.dp)
                            )
                        }
                        state.stage == PipelineStage.FAILED -> {
                            Icon(
                                CrossProfileIcons.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(56.dp)
                            )
                        }
                        else -> {
                            Icon(
                                CrossProfileIcons.TravelExplore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(48.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = state.errorTitle ?: state.stage.labelFor(engine),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = state.errorMessage
                            ?: state.multiProgressLabel?.takeIf { state.isRunning }
                            ?: state.stage.detailFor(engine),
                        style = MaterialTheme.typography.bodyMedium
                    )

                    if (!state.errorRecoverableHint.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
                        ) {
                            Text(
                                text = state.errorRecoverableHint!!,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    if (state.isRunning || state.stage == PipelineStage.AWAITING_USER_CAPTCHA) {
                        Spacer(Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = { app.pipeline.cancelActive() },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            border = BorderStroke(
                                1.5.dp,
                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.6f)
                            )
                        ) {
                            Icon(CrossProfileIcons.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Cancel detection", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (state.stage == PipelineStage.AWAITING_USER_CAPTCHA) {
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = {
                            context.startActivity(
                                Intent(context, BraveSearchHostActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                }
                            )
                        }) {
                            Icon(CrossProfileIcons.TravelExplore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open ${engine.shortName} verification")
                        }
                    }

                    if (state.canOpenDestination) {
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = {
                                val plat = state.destinationPlatform ?: return@Button
                                val user = state.identifiedUsername ?: return@Button
                                UsernameValidator.validateAndBuild(user, plat, directUrl = state.destinationUrl)?.let {
                                    ProfileLauncher.launch(context, it, customPackageName = prefs.customPackageFor(plat))
                                }
                            }) {
                                Icon(CrossProfileIcons.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open @${state.identifiedUsername}")
                            }
                            if (!isHistoryView && (state.stage == PipelineStage.COMPLETED || state.stage == PipelineStage.FAILED)) {
                                FilledTonalButton(onClick = {
                                    PipelineController.resetToIdle()
                                    onBack()
                                }) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Done")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Dynamic Animated Branching Pipeline Diagram (Screenshot -> AI Call 1 -> Waves of 6 -> OSINT / Fallback fork)
        item {
            DynamicPipelineFlowCard(
                state = state,
                engine = engine
            )
        }

        // Live OSINT Tools & Fallback card
        if (state.wikidataStatus != null ||
            state.pivotStatus != null ||
            state.stage == PipelineStage.QUERYING_WIKIDATA ||
            state.stage == PipelineStage.RUNNING_USERNAME_PIVOT
        ) {
            item {
                val wikiDone = PipelineStage.QUERYING_WIKIDATA in state.completedStages
                val wikiActive = state.stage == PipelineStage.QUERYING_WIKIDATA && state.isRunning
                val pivotDone = PipelineStage.RUNNING_USERNAME_PIVOT in state.completedStages
                val pivotActive = state.stage == PipelineStage.RUNNING_USERNAME_PIVOT && state.isRunning
                val fallbackSkipped = PipelineStage.OPENING_BRAVE_SEARCH in state.skippedStages
                val fallbackActive = state.stage.isFallbackStage && state.isRunning
                val fallbackUsed = PipelineStage.OPENING_BRAVE_SEARCH in state.completedStages

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "OSINT Tools & Fallback",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OsintToolStatusRow(
                            title = "Tool 1 • Wikidata Knowledge Graph",
                            subtitle = state.wikidataStatus ?: "Pending…",
                            pillText = when {
                                wikiActive -> "Running"
                                state.wikidataMatchCount > 0 -> "${state.wikidataMatchCount} found"
                                wikiDone -> "No entity"
                                else -> "Queued"
                            },
                            positive = state.wikidataMatchCount > 0,
                            active = wikiActive
                        )
                        OsintToolStatusRow(
                            title = "Tool 2 • Username Pivot & Link-in-Bio",
                            subtitle = state.pivotStatus ?: "Queued after Wikidata…",
                            pillText = when {
                                pivotActive -> "Running"
                                state.pivotMatchCount > 0 -> "${state.pivotMatchCount} found"
                                pivotDone -> "Checked"
                                else -> "Queued"
                            },
                            positive = state.pivotMatchCount > 0,
                            active = pivotActive
                        )
                        OsintToolStatusRow(
                            title = "Fallback • ${engine.displayName}",
                            subtitle = when {
                                fallbackSkipped -> "Not needed — resolved via OSINT (0 CAPTCHAs)"
                                fallbackActive -> state.stage.detailFor(engine)
                                fallbackUsed -> "Ran because OSINT results were incomplete"
                                else -> "Only runs if Tool 1 + Tool 2 miss profiles"
                            },
                            pillText = when {
                                fallbackSkipped -> "Skipped"
                                fallbackActive -> "Active"
                                fallbackUsed -> "Used"
                                else -> "Standby"
                            },
                            positive = fallbackSkipped || fallbackUsed,
                            active = fallbackActive
                        )
                    }
                }
            }
        }

        // Multi-Detection results card (ALL discovered usernames & platforms, grouped by person)
        if (state.multiMatches.isNotEmpty()) {
            item {
                val groupedByPerson = state.multiMatches.groupBy { it.personName }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Discovered Profiles (${state.multiMatches.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (groupedByPerson.size > 1) {
                                StatusPill(
                                    text = "${groupedByPerson.size} people",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        groupedByPerson.entries.forEachIndexed { groupIdx, (personName, matches) ->
                            if (groupIdx > 0) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            }
                            if (groupedByPerson.size > 1) {
                                Text(
                                    text = personName,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            matches.forEach { match ->
                                val pct = (match.confidence * 100).toInt().coerceIn(0, 100)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (groupedByPerson.size > 1) {
                                                val star = if (match.isTopMatch) "★ " else ""
                                                "$star${match.platformDisplayLabel()} • @${match.username}"
                                            } else {
                                                if (match.isTopMatch) "★ ${match.personName}" else match.personName
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (match.isTopMatch) FontWeight.Bold else FontWeight.SemiBold
                                        )
                                        Text(
                                            text = buildString {
                                                if (groupedByPerson.size == 1) {
                                                    append("${match.platformDisplayLabel()} • @${match.username}")
                                                }
                                                if (!match.sourceTag.isNullOrBlank()) {
                                                    if (isNotEmpty()) append(" • ")
                                                    append(match.sourceTag)
                                                }
                                                if (match.isTopMatch) {
                                                    if (isNotEmpty()) append(" • ")
                                                    append("Best match")
                                                }
                                                if (pct > 0) {
                                                    if (isNotEmpty()) append(" ")
                                                    append("($pct%)")
                                                }
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (match.isTopMatch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    FilledTonalButton(onClick = {
                                        UsernameValidator.validateAndBuild(match.username, match.destinationPlatform, directUrl = match.canonicalUrl)?.let {
                                            ProfileLauncher.launch(context, it, customPackageName = prefs.customPackageFor(match.destinationPlatform))
                                        }
                                    }) {
                                        Text("Open")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Live extracted summary card
        if (!state.extractedName.isNullOrBlank() || !state.identifiedUsername.isNullOrBlank()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Identification Summary",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        state.extractedName?.let {
                            DetailRow("Stage 1 • Person name", it)
                        }
                        state.resolutionSummary?.let {
                            DetailRow("Resolved via", it)
                        }
                        state.searchQuery?.let {
                            DetailRow("Fallback ${engine.displayName} query", it)
                        }
                        if (state.scrapedResultsCount > 0) {
                            DetailRow("Scraped results", "${state.scrapedResultsCount} structured items")
                        }
                        state.identifiedUsername?.let {
                            DetailRow("Stage 2 • Username", "@$it")
                        }
                        state.destinationUrl?.let {
                            DetailRow("Validated URL", it)
                        }
                        state.identificationReason?.let {
                            DetailRow("Match reason", it)
                        }
                    }
                }
            }
        }

        // Extraction diagnostics card
        state.extractionDiagnostics?.let { diag ->
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${diag.searchEngine.displayName} Extraction Diagnostics",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            StatusPill(
                                text = if (diag.isComplete) "Complete" else "Partial",
                                containerColor = if (diag.isComplete) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                },
                                contentColor = if (diag.isComplete) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                }
                            )
                        }
                        diag.highestLevelSucceeded?.let {
                            DetailRow("Highest level", "Level ${it.level}: ${it.label}")
                        }
                        DetailRow("Raw HTML (Jsoup)", "${diag.rawHtmlResultCount} results")
                        DetailRow("Rendered DOM (JS)", "${diag.renderedDomResultCount} results")
                        DetailRow("Scroll iterations", "${diag.scrollIterations}")
                        DetailRow("Fallback screenshots", "${diag.screenshotsCaptured}")
                        DetailRow("Rendered text size", "${diag.visibleTextLength} chars")
                        diag.incompleteReason?.let {
                            DetailRow("Note", it)
                        }
                    }
                }
            }
        }

        // 12-stage timeline (Capture -> AI Call 1 -> Wikidata -> Pivot -> Fallback -> Delivery)
        item {
            ExpressiveSectionHeader(title = "Pipeline Stages")
        }

        itemsIndexed(ORDERED_STAGES) { index, stage ->
            val isSkipped = stage in state.skippedStages
            val isDone = stage in state.completedStages
            val isActive = state.stage == stage && state.isRunning
            val firstUnresolved = ORDERED_STAGES.firstOrNull {
                it !in state.completedStages && it !in state.skippedStages
            }
            val isFailedHere = state.stage == PipelineStage.FAILED && !isDone && !isSkipped && stage == firstUnresolved
            val subtitleText = when {
                stage == PipelineStage.QUERYING_WIKIDATA && !state.wikidataStatus.isNullOrBlank() ->
                    state.wikidataStatus
                stage == PipelineStage.RUNNING_USERNAME_PIVOT && !state.pivotStatus.isNullOrBlank() ->
                    state.pivotStatus
                isSkipped ->
                    "Skipped — resolved via OSINT (0 CAPTCHAs)"
                isActive ->
                    stage.detailFor(engine)
                else -> null
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StageStatusDot(
                    isDone = isDone,
                    isActive = isActive,
                    isFailed = isFailedHere,
                    isSkipped = isSkipped
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${index + 1}. ${stage.labelFor(engine)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isActive || isDone) FontWeight.SemiBold else FontWeight.Normal,
                        color = when {
                            isActive -> MaterialTheme.colorScheme.primary
                            isSkipped -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                    )
                    if (!subtitleText.isNullOrBlank()) {
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                alpha = if (isSkipped) 0.7f else 1f
                            )
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun OsintToolStatusRow(
    title: String,
    subtitle: String,
    pillText: String,
    positive: Boolean,
    active: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        StatusPill(
            text = pillText,
            containerColor = when {
                active -> MaterialTheme.colorScheme.primaryContainer
                positive -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHighest
            },
            contentColor = when {
                active -> MaterialTheme.colorScheme.onPrimaryContainer
                positive -> MaterialTheme.colorScheme.onSecondaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
