package com.shroud.crossprofile.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.core.model.AIProviderType
import com.shroud.crossprofile.core.model.IdentificationOutcome
import com.shroud.crossprofile.core.model.MultiProfileMatch
import com.shroud.crossprofile.core.model.PersonBranchState
import com.shroud.crossprofile.core.model.PersonBranchStatus
import com.shroud.crossprofile.core.model.PipelineSnapshot
import com.shroud.crossprofile.core.model.PipelineStage
import com.shroud.crossprofile.core.model.PipelineUiState
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.preferences.UserPreferences
import com.shroud.crossprofile.core.util.ImageUtils
import com.shroud.crossprofile.core.util.UsernameValidator
import com.shroud.crossprofile.data.db.IdentificationEntity
import com.shroud.crossprofile.platform.ProfileLauncher
import com.shroud.crossprofile.ui.components.CrossProfileIcons
import com.shroud.crossprofile.ui.components.DirectionBadge
import com.shroud.crossprofile.ui.components.StatusPill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One collapsed History card representing an entire screenshot run (collapsing legacy multi-row
 * entries that share the same [IdentificationEntity.thumbnailPath] into a single card).
 */
data class HistoryRunGroup(
    val key: String,
    val primary: IdentificationEntity,
    val entries: List<IdentificationEntity>,
    val pipelineState: PipelineUiState
)

/**
 * Groups Room history rows so each screenshot produces EXACTLY ONE card (newest first).
 * Rows without a thumbnail remain individual cards keyed by database row ID.
 */
fun groupHistoryByScreenshot(entries: List<IdentificationEntity>): List<HistoryRunGroup> {
    if (entries.isEmpty()) return emptyList()
    val grouped = LinkedHashMap<String, MutableList<IdentificationEntity>>()
    entries.sortedByDescending { it.timestampMs }.forEach { entry ->
        val key = entry.thumbnailPath?.takeIf { it.isNotBlank() } ?: "id:${entry.id}"
        grouped.getOrPut(key) { mutableListOf() }.add(entry)
    }
    return grouped.map { (key, rows) ->
        val primary = rows.firstOrNull { !it.pipelineSnapshotJson.isNullOrBlank() } ?: rows.first()
        val uiState = buildPipelineUiStateForGroup(primary, rows)
        HistoryRunGroup(
            key = key,
            primary = primary,
            entries = rows,
            pipelineState = uiState
        )
    }
}

/**
 * Reconstructs a full [PipelineUiState] for a History card: uses the exact saved JSON snapshot
 * when available (v3+), or cleanly synthesizes one from grouped legacy rows (pre-v3).
 */
fun buildPipelineUiStateForGroup(
    primary: IdentificationEntity,
    rows: List<IdentificationEntity>
): PipelineUiState {
    PipelineSnapshot.fromJson(primary.pipelineSnapshotJson)?.let { return it }

    val (srcP, _) = SocialPlatform.parseStorageKey(primary.sourcePlatform)
    val (dstP, _) = SocialPlatform.parseStorageKey(primary.destinationPlatform)
    val provider = runCatching { AIProviderType.valueOf(primary.aiProvider) }.getOrNull()
    val outcome = runCatching { IdentificationOutcome.valueOf(primary.outcome) }.getOrDefault(IdentificationOutcome.SUCCESS)
    val isFailed = outcome == IdentificationOutcome.FAILED

    val synthesizedMatches = rows.mapNotNull { row ->
        val (rowDst, rowCustom) = SocialPlatform.parseStorageKey(row.destinationPlatform)
        val rawUser = row.destinationUsername?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val url = row.destinationUrl?.takeIf { it.isNotBlank() }
            ?: UsernameValidator.validateAndBuild(rawUser, rowDst)?.canonicalUrl
            ?: return@mapNotNull null
        MultiProfileMatch(
            personName = row.personName,
            destinationPlatform = rowDst,
            customPlatformName = rowCustom,
            username = rawUser,
            canonicalUrl = url,
            confidence = row.confidence,
            reason = row.extractionLevel?.let { "Saved via $it" },
            isTopMatch = true,
            sourceTag = row.extractionLevel
        )
    }.distinctBy { "${it.personName.lowercase()}|${it.platformStorageKey()}|${it.username.lowercase()}" }

    val distinctPeople = rows.map { it.personName }.distinct()
    val usedFallback = rows.any {
        val tag = it.extractionLevel.orEmpty()
        tag.contains("Google", ignoreCase = true) || tag.contains("Brave", ignoreCase = true)
    }
    val usedWiki = rows.any { it.extractionLevel.orEmpty().contains("Wikidata", ignoreCase = true) }
    val usedPivot = rows.any {
        val tag = it.extractionLevel.orEmpty()
        tag.contains("Pivot", ignoreCase = true) || tag.contains("Link-in-Bio", ignoreCase = true)
    }

    val fallbackSet = setOf(
        PipelineStage.OPENING_BRAVE_SEARCH,
        PipelineStage.LOADING_RESULTS,
        PipelineStage.SCRAPING_CONTENT,
        PipelineStage.SENDING_TO_AI
    )
    val completed = buildSet {
        add(PipelineStage.CAPTURING_SCREEN)
        add(PipelineStage.DETECTING_PLATFORM)
        add(PipelineStage.EXTRACTING_NAME)
        add(PipelineStage.QUERYING_WIKIDATA)
        add(PipelineStage.RUNNING_USERNAME_PIVOT)
        if (usedFallback) addAll(fallbackSet)
        if (!isFailed) {
            add(PipelineStage.IDENTIFYING_USERNAME)
            add(PipelineStage.VALIDATING_DESTINATION)
            add(PipelineStage.OPENING_PROFILE)
        }
    }

    val synthesizedBranches = distinctPeople.mapIndexed { idx, name ->
        val personMatches = synthesizedMatches.filter { it.personName.equals(name, ignoreCase = true) }
        val personTookFallback = rows
            .filter { it.personName.equals(name, ignoreCase = true) }
            .any {
                val tag = it.extractionLevel.orEmpty()
                tag.contains("Google", ignoreCase = true) || tag.contains("Brave", ignoreCase = true)
            }
        val wikiCount = personMatches.count { it.sourceTag.orEmpty().contains("Wikidata", ignoreCase = true) }
        val pivotCount = personMatches.count {
            val tag = it.sourceTag.orEmpty()
            tag.contains("Pivot", ignoreCase = true) || tag.contains("Link-in-Bio", ignoreCase = true)
        }
        val fbCount = personMatches.count {
            val tag = it.sourceTag.orEmpty()
            tag.contains("Google", ignoreCase = true) || tag.contains("Brave", ignoreCase = true)
        }
        PersonBranchState(
            id = "$idx:${name.lowercase()}",
            index = idx,
            batchIndex = idx / 6,
            personName = name,
            visibleUsername = rows.firstOrNull { it.personName.equals(name, ignoreCase = true) }?.sourceUsername,
            status = when {
                personMatches.isEmpty() -> PersonBranchStatus.FAILED
                personTookFallback -> PersonBranchStatus.FALLBACK_DONE
                else -> PersonBranchStatus.OSINT_DONE
            },
            wikidataHits = wikiCount,
            pivotHits = pivotCount,
            fallbackHits = fbCount,
            totalMatches = personMatches.size,
            tookFallbackPath = personTookFallback,
            detail = if (personMatches.isEmpty()) {
                primary.errorSummary ?: "No matches saved"
            } else if (personTookFallback) {
                "Saved ${personMatches.size} link(s) via fallback search"
            } else {
                "Saved ${personMatches.size} link(s) via OSINT"
            }
        )
    }

    return PipelineUiState(
        isRunning = false,
        stage = if (isFailed) PipelineStage.FAILED else PipelineStage.COMPLETED,
        completedStages = completed,
        skippedStages = if (usedFallback) emptySet() else fallbackSet,
        activeProvider = provider,
        activeModelId = primary.modelId,
        sourcePlatform = srcP,
        destinationPlatform = dstP,
        extractedName = primary.personName,
        extractedSourceUsername = primary.sourceUsername,
        extractionConfidence = primary.confidence,
        identifiedUsername = primary.destinationUsername,
        identificationConfidence = primary.confidence,
        destinationUrl = primary.destinationUrl,
        errorTitle = if (isFailed) "Identification failed" else null,
        errorMessage = primary.errorSummary,
        multiMatches = synthesizedMatches,
        resolutionSummary = primary.extractionLevel,
        wikidataMatchCount = if (usedWiki) synthesizedBranches.sumOf { it.wikidataHits } else 0,
        wikidataStatus = if (usedWiki) "Matched via Wikidata" else "No Wikidata entity matched",
        pivotMatchCount = if (usedPivot) synthesizedBranches.sumOf { it.pivotHits } else 0,
        pivotStatus = if (usedPivot) "Matched via Username Pivot / Link-in-Bio" else "No extra pivot matches",
        personBranches = synthesizedBranches,
        currentBatchIndex = 0,
        totalBatches = if (synthesizedBranches.isEmpty()) 0 else ((synthesizedBranches.size - 1) / 6) + 1,
        batchSize = 6,
        startedAtMs = primary.timestampMs,
        finishedAtMs = primary.timestampMs
    )
}

@Composable
fun HistoryScreen(app: CrossProfileApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by app.preferences.preferencesFlow.collectAsState(initial = UserPreferences())
    var searchQuery by remember { mutableStateOf("") }
    var showClearDialog by remember { mutableStateOf(false) }
    var openedGroup by remember { mutableStateOf<HistoryRunGroup?>(null) }
    var fullScreenEntry by remember { mutableStateOf<IdentificationEntity?>(null) }

    val entries by remember(searchQuery) {
        app.historyRepository.search(searchQuery)
    }.collectAsState(initial = emptyList())

    val groups = remember(entries) { groupHistoryByScreenshot(entries) }

    val reopenPrimary: (IdentificationEntity) -> Unit = { item ->
        val (dst, _) = SocialPlatform.parseStorageKey(item.destinationPlatform)
        val user = item.destinationUsername
        val url = item.destinationUrl
        if (!user.isNullOrBlank() || !url.isNullOrBlank()) {
            UsernameValidator.validateAndBuild(user, dst, directUrl = url)?.let {
                ProfileLauncher.launch(context, it, customPackageName = prefs.customPackageFor(dst))
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear all history?") },
            text = { Text("This permanently deletes all saved identification records and local screenshots from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    fullScreenEntry = null
                    openedGroup = null
                    scope.launch {
                        app.historyRepository.clearAll()
                        withContext(Dispatchers.IO) {
                            ImageUtils.clearHistoryThumbnails(app.filesDir)
                        }
                    }
                    showClearDialog = false
                }) {
                    Text("Clear all", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Opens the EXACT same full Pipeline screen (diagram, OSINT counts, all usernames, diagnostics, timeline)
    openedGroup?.let { group ->
        Dialog(
            onDismissRequest = {
                fullScreenEntry = null
                openedGroup = null
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                color = MaterialTheme.colorScheme.background
            ) {
                PipelineDetailContent(
                    app = app,
                    state = group.pipelineState,
                    prefs = prefs,
                    title = "Saved Pipeline",
                    thumbnailPath = group.primary.thumbnailPath,
                    onOpenScreenshot = {
                        if (!group.primary.thumbnailPath.isNullOrBlank()) {
                            fullScreenEntry = group.primary
                        }
                    },
                    onDeleteHistory = {
                        fullScreenEntry = null
                        openedGroup = null
                        scope.launch { app.historyRepository.deleteGroupSafely(group.entries) }
                    },
                    onBack = {
                        fullScreenEntry = null
                        openedGroup = null
                    }
                )
            }
        }
    }

    fullScreenEntry?.let { entry ->
        FullScreenScreenshotDialog(
            entry = entry,
            onDismiss = { fullScreenEntry = null }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "History",
                        style = MaterialTheme.typography.headlineLarge
                    )
                    Text(
                        text = "One card per screenshot — tap to open its full pipeline & all usernames.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (groups.isNotEmpty()) {
                    IconButton(onClick = { showClearDialog = true }) {
                        Icon(
                            CrossProfileIcons.DeleteSweep,
                            contentDescription = "Clear all history",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search name, handle, or platform…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (groups.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            CrossProfileIcons.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (searchQuery.isBlank()) "No history yet" else "No matching records",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        } else {
            items(groups, key = { it.key }) { group ->
                HistoryRunCard(
                    group = group,
                    onOpenCard = { openedGroup = group },
                    onReopen = { reopenPrimary(group.primary) },
                    onDelete = {
                        if (openedGroup?.key == group.key) {
                            fullScreenEntry = null
                            openedGroup = null
                        }
                        scope.launch { app.historyRepository.deleteGroupSafely(group.entries) }
                    }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun HistoryRunCard(
    group: HistoryRunGroup,
    onOpenCard: () -> Unit,
    onReopen: () -> Unit,
    onDelete: () -> Unit
) {
    val entry = group.primary
    val state = group.pipelineState
    val (srcPlat, srcCust) = SocialPlatform.parseStorageKey(entry.sourcePlatform)
    val (dstPlat, dstCust) = SocialPlatform.parseStorageKey(entry.destinationPlatform)
    val srcShort = srcCust?.take(4)?.uppercase() ?: srcPlat.shortName
    val dstShort = dstCust?.take(4)?.uppercase() ?: dstPlat.shortName
    val outcome = runCatching { IdentificationOutcome.valueOf(entry.outcome) }.getOrNull()
    val dateFormatter = remember { SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.getDefault()) }
    val timestamp = remember(entry.timestampMs, dateFormatter) { dateFormatter.format(Date(entry.timestampMs)) }
    val canReopen = !entry.destinationUrl.isNullOrBlank() && !entry.destinationUsername.isNullOrBlank()
    val matchCount = state.multiMatches.size
    val peopleCount = state.personBranches.size.coerceAtLeast(
        state.multiMatches.map { it.personName.lowercase() }.distinct().size
    )

    Card(
        onClick = onOpenCard,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val thumbBitmap by produceState<ImageBitmap?>(initialValue = null, entry.thumbnailPath) {
                    value = withContext(Dispatchers.IO) {
                        entry.thumbnailPath?.let { path ->
                            ImageUtils.decodeSampledBitmap(path, maxDimension = 200)?.asImageBitmap()
                        }
                    }
                }
                val loadedThumb = thumbBitmap
                if (loadedThumb != null) {
                    Image(
                        bitmap = loadedThumb,
                        contentDescription = "Screenshot thumbnail",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = entry.personName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            DirectionBadge(srcShort, dstShort)
                        }
                        StatusPill(
                            text = outcome?.label ?: entry.outcome,
                            containerColor = if (outcome == IdentificationOutcome.SUCCESS) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                            contentColor = if (outcome == IdentificationOutcome.SUCCESS) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Text(
                text = buildString {
                    if (matchCount > 0) append("$matchCount ${if (matchCount == 1) "profile" else "profiles"}")
                    if (peopleCount > 1) {
                        if (isNotEmpty()) append(" • ")
                        append("$peopleCount people")
                    }
                    if (!entry.destinationUsername.isNullOrBlank()) {
                        if (isNotEmpty()) append(" • ")
                        append("Top: @${entry.destinationUsername}")
                    }
                }.ifBlank { "Tap to inspect saved pipeline" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${entry.aiProvider} (${entry.modelId}) • ${(entry.confidence * 100).toInt()}% confidence",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            entry.extractionLevel?.let {
                Text(
                    text = "Via: $it",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }
            entry.errorSummary?.let {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$timestamp • Tap for full pipeline",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
                Row {
                    if (canReopen) {
                        TextButton(onClick = onReopen) {
                            Icon(CrossProfileIcons.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reopen")
                        }
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = "Delete saved run",
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FullScreenScreenshotDialog(
    entry: IdentificationEntity,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    val fullBitmap by produceState<ImageBitmap?>(initialValue = null, entry.thumbnailPath) {
        value = withContext(Dispatchers.IO) {
            entry.thumbnailPath?.let { path ->
                ImageUtils.decodeSampledBitmap(path, maxDimension = 1600)?.asImageBitmap()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            val loaded = fullBitmap
            if (loaded != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.05f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.5f
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val next = (scale * zoom).coerceIn(1f, 5f)
                                scale = next
                                offset = if (next <= 1.01f) {
                                    Offset.Zero
                                } else {
                                    Offset(
                                        x = (offset.x + pan.x).coerceIn(-1200f, 1200f),
                                        y = (offset.y + pan.y).coerceIn(-1200f, 1200f)
                                    )
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = loaded,
                        contentDescription = "Full-screen saved screenshot",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            )
                    )
                }
            } else {
                Text(
                    text = "Screenshot unavailable",
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.6f))
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .align(Alignment.TopCenter),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.personName,
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!entry.destinationUsername.isNullOrBlank()) {
                        Text(
                            text = "@${entry.destinationUsername}",
                            color = Color.White.copy(alpha = 0.75f),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Close full-screen screenshot",
                        tint = Color.White
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(99.dp),
                color = Color.Black.copy(alpha = 0.6f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp)
                    .then(
                        if (scale > 1.05f) {
                            Modifier.clickable {
                                scale = 1f
                                offset = Offset.Zero
                            }
                        } else {
                            Modifier
                        }
                    )
            ) {
                Text(
                    text = if (scale <= 1.05f) {
                        "Pinch or double-tap to zoom"
                    } else {
                        "${(scale * 100).toInt()}% • Tap to reset"
                    },
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}
