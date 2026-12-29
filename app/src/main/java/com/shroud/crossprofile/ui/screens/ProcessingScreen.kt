package com.shroud.crossprofile.ui.screens

import com.shroud.crossprofile.ui.components.CrossProfileIcons

import android.content.Intent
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.browser.BraveSearchHostActivity
import com.shroud.crossprofile.core.model.PipelineStage
import com.shroud.crossprofile.core.util.UsernameValidator
import com.shroud.crossprofile.pipeline.PipelineController
import com.shroud.crossprofile.platform.ProfileLauncher
import com.shroud.crossprofile.ui.components.DirectionBadge
import com.shroud.crossprofile.ui.components.ExpressiveSectionHeader
import com.shroud.crossprofile.ui.components.StageStatusDot
import com.shroud.crossprofile.ui.components.StatusPill

private val ORDERED_STAGES = listOf(
    PipelineStage.CAPTURING_SCREEN,
    PipelineStage.DETECTING_PLATFORM,
    PipelineStage.EXTRACTING_NAME,
    PipelineStage.OPENING_BRAVE_SEARCH,
    PipelineStage.LOADING_RESULTS,
    PipelineStage.SCRAPING_CONTENT,
    PipelineStage.SENDING_TO_AI,
    PipelineStage.IDENTIFYING_USERNAME,
    PipelineStage.VALIDATING_DESTINATION,
    PipelineStage.OPENING_PROFILE
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProcessingScreen(
    app: CrossProfileApp,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val state by PipelineController.state.collectAsState()
    val prefs by app.preferences.preferencesFlow.collectAsState(initial = com.shroud.crossprofile.core.preferences.UserPreferences())
    val engine = state.searchEngine

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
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
                        text = "Identification Pipeline",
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
                        text = state.errorMessage ?: state.stage.detailFor(engine),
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
                            if (state.stage == PipelineStage.COMPLETED || state.stage == PipelineStage.FAILED) {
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

        // Multi-Detection results card (fallback when overlay permission isn't granted)
        if (state.multiMatches.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Discovered Profiles (${state.multiMatches.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        state.multiMatches.forEach { match ->
                            val pct = (match.confidence * 100).toInt().coerceIn(0, 100)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (match.isTopMatch) "★ ${match.personName}" else match.personName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (match.isTopMatch) FontWeight.Bold else FontWeight.SemiBold
                                    )
                                    Text(
                                        text = buildString {
                                            append("${match.platformDisplayLabel()} • ${match.username}")
                                            if (!match.sourceTag.isNullOrBlank()) append(" • ${match.sourceTag}")
                                            if (match.isTopMatch) append(" • Best match")
                                            if (pct > 0) append(" ($pct%)")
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

        // 10-stage timeline
        item {
            ExpressiveSectionHeader(title = "Pipeline Stages")
        }

        items(ORDERED_STAGES) { stage ->
            val isDone = stage in state.completedStages
            val isActive = state.stage == stage && state.isRunning
            val isFailedHere = state.stage == PipelineStage.FAILED &&
                !isDone &&
                stage.stepIndex == (state.completedStages.maxOfOrNull { it.stepIndex } ?: 0) + 1

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StageStatusDot(isDone = isDone, isActive = isActive, isFailed = isFailedHere)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${stage.stepIndex}. ${stage.labelFor(engine)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isActive || isDone) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                    if (isActive) {
                        Text(
                            text = stage.detailFor(engine),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(20.dp)) }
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
