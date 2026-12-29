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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.shroud.crossprofile.core.model.IdentificationOutcome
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

@Composable
fun HistoryScreen(app: CrossProfileApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by app.preferences.preferencesFlow.collectAsState(initial = UserPreferences())
    var searchQuery by remember { mutableStateOf("") }
    var showClearDialog by remember { mutableStateOf(false) }
    var openedEntry by remember { mutableStateOf<IdentificationEntity?>(null) }
    var fullScreenEntry by remember { mutableStateOf<IdentificationEntity?>(null) }

    val entries by remember(searchQuery) {
        app.historyRepository.search(searchQuery)
    }.collectAsState(initial = emptyList())

    val reopenEntry: (IdentificationEntity) -> Unit = { item ->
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
                    openedEntry = null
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

    openedEntry?.let { entry ->
        HistoryEntryDetailDialog(
            entry = entry,
            onDismiss = {
                fullScreenEntry = null
                openedEntry = null
            },
            onOpenScreenshot = {
                if (!entry.thumbnailPath.isNullOrBlank()) {
                    fullScreenEntry = entry
                }
            },
            onReopen = { reopenEntry(entry) },
            onDelete = {
                fullScreenEntry = null
                openedEntry = null
                scope.launch { app.historyRepository.deleteEntrySafely(entry) }
            }
        )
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
                        text = "Saved screenshots & search metadata — stored locally, excluded from backups.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (entries.isNotEmpty()) {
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

        if (entries.isEmpty()) {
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
            items(entries, key = { it.id }) { item ->
                HistoryEntryCard(
                    entry = item,
                    onOpenCard = { openedEntry = item },
                    onReopen = { reopenEntry(item) },
                    onDelete = {
                        if (openedEntry?.id == item.id) {
                            fullScreenEntry = null
                            openedEntry = null
                        }
                        scope.launch { app.historyRepository.deleteEntrySafely(item) }
                    }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun HistoryEntryCard(
    entry: IdentificationEntity,
    onOpenCard: () -> Unit,
    onReopen: () -> Unit,
    onDelete: () -> Unit
) {
    val (srcPlat, srcCust) = SocialPlatform.parseStorageKey(entry.sourcePlatform)
    val (dstPlat, dstCust) = SocialPlatform.parseStorageKey(entry.destinationPlatform)
    val srcShort = srcCust?.take(4)?.uppercase() ?: srcPlat.shortName
    val dstShort = dstCust?.take(4)?.uppercase() ?: dstPlat.shortName
    val outcome = runCatching { IdentificationOutcome.valueOf(entry.outcome) }.getOrNull()
    val dateFormatter = remember { SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.getDefault()) }
    val timestamp = remember(entry.timestampMs, dateFormatter) { dateFormatter.format(Date(entry.timestampMs)) }
    val canReopen = !entry.destinationUrl.isNullOrBlank() && !entry.destinationUsername.isNullOrBlank()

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

            if (!entry.destinationUsername.isNullOrBlank()) {
                Text(
                    text = "Destination: @${entry.destinationUsername}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            }
            Text(
                text = "${entry.aiProvider} (${entry.modelId}) • ${(entry.confidence * 100).toInt()}% confidence",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            entry.extractionLevel?.let {
                Text(
                    text = "Extraction: $it",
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
                    text = timestamp,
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
                            contentDescription = "Delete entry",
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
private fun HistoryEntryDetailDialog(
    entry: IdentificationEntity,
    onDismiss: () -> Unit,
    onOpenScreenshot: () -> Unit,
    onReopen: () -> Unit,
    onDelete: () -> Unit
) {
    val (srcPlatform, srcCustom) = SocialPlatform.parseStorageKey(entry.sourcePlatform)
    val (dstPlatform, dstCustom) = SocialPlatform.parseStorageKey(entry.destinationPlatform)
    val srcName = srcCustom ?: srcPlatform.displayName
    val dstName = dstCustom ?: dstPlatform.displayName
    val srcShort = srcCustom?.take(4)?.uppercase() ?: srcPlatform.shortName
    val dstShort = dstCustom?.take(4)?.uppercase() ?: dstPlatform.shortName
    val outcome = runCatching { IdentificationOutcome.valueOf(entry.outcome) }.getOrNull()
    val dateFormatter = remember { SimpleDateFormat("MMM d, yyyy • HH:mm:ss", Locale.getDefault()) }
    val timestamp = remember(entry.timestampMs, dateFormatter) { dateFormatter.format(Date(entry.timestampMs)) }
    val canReopen = !entry.destinationUrl.isNullOrBlank() && !entry.destinationUsername.isNullOrBlank()

    val previewBitmap by produceState<ImageBitmap?>(initialValue = null, entry.thumbnailPath) {
        value = withContext(Dispatchers.IO) {
            entry.thumbnailPath?.let { path ->
                ImageUtils.decodeSampledBitmap(path, maxDimension = 720)?.asImageBitmap()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Text(
                        text = "Search Details",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = "Delete entry",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val loadedPreview = previewBitmap
                    if (loadedPreview != null) {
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
                                    .height(240.dp)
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
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    CrossProfileIcons.ImageSearch,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.outline
                                )
                                Text(
                                    text = "No screenshot saved for this entry",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = entry.personName,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                DirectionBadge(srcShort, dstShort)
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

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            DetailRow(
                                label = "Source platform",
                                value = if (!entry.sourceUsername.isNullOrBlank()) {
                                    "$srcName (@${entry.sourceUsername})"
                                } else {
                                    srcName
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            DetailRow(label = "Destination platform", value = dstName)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            DetailRow(
                                label = "Destination username",
                                value = entry.destinationUsername?.takeIf { it.isNotBlank() }?.let { "@$it" } ?: "Not found"
                            )
                            if (!entry.destinationUrl.isNullOrBlank()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                DetailRow(label = "Destination URL", value = entry.destinationUrl)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            DetailRow(label = "Confidence", value = "${(entry.confidence * 100).toInt()}%")
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            DetailRow(label = "AI Provider & Model", value = "${entry.aiProvider} • ${entry.modelId}")
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            DetailRow(label = "Extraction Method", value = entry.extractionLevel ?: "—")
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            DetailRow(label = "Captured", value = timestamp)
                        }
                    }

                    if (!entry.errorSummary.isNullOrBlank()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    CrossProfileIcons.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = entry.errorSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onReopen,
                            enabled = canReopen,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(CrossProfileIcons.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open in $dstName", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(onClick = onDelete) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Delete")
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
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
