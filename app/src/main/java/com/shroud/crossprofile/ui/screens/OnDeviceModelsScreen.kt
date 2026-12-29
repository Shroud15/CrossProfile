package com.shroud.crossprofile.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.core.preferences.UserPreferences
import com.shroud.crossprofile.screening.OnDeviceModelCatalog
import com.shroud.crossprofile.ui.components.ExpressiveSectionHeader
import com.shroud.crossprofile.ui.components.StatusPill
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnDeviceModelsScreen(
    app: CrossProfileApp,
    prefs: UserPreferences,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val installedIds by app.modelManager.installedPackIds.collectAsState()
    val activeDownload by app.modelManager.activeDownload.collectAsState()
    val errorBanner by app.modelManager.lastError.collectAsState()
    val ocrDetectorInstalled = OnDeviceModelCatalog.ocrDetectorPack.id in installedIds
    val ocrReady = com.shroud.crossprofile.screening.OnDeviceModelManager.canRunOcr(installedIds)

    val usedMb = remember(installedIds) {
        app.modelManager.totalDiskUsageBytes() / (1024.0 * 1024.0)
    }

    val grouped = remember {
        OnDeviceModelCatalog.allPacks.groupBy { it.category }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("On-Device Models", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "ONNX Runtime • %.1f MB stored locally".format(usedMb),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Staged early-exit pipeline for non-FB/IG screenshots: YuNet Face (~0.23 MB) → YOLO11n Person → PP-OCRv3 Mobile (2.4 MB) → Quantized Multilingual NER (PER only). Saves unnecessary AI tokens by skipping screenshots with no face, person, or name.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        errorBanner?.let { msg ->
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        grouped.forEach { (category, packs) ->
            item { ExpressiveSectionHeader(title = category.label) }
            items(packs, key = { it.id }) { pack ->
                val isInstalled = pack.id in installedIds
                val isDownloading = activeDownload?.packId == pack.id
                val langKey = pack.id.removePrefix("ocr_lang_")
                val isLangPack = pack.id.startsWith("ocr_lang_")
                val langEnabled = langKey in prefs.ocrLanguagePacks

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = pack.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    StatusPill(
                                        text = if (isInstalled) "Installed" else pack.approxSizeLabel,
                                        containerColor = if (isInstalled) {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        },
                                        contentColor = if (isInstalled) {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        icon = if (isInstalled) Icons.Rounded.CheckCircle else null
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = pack.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (isLangPack && isInstalled && !ocrDetectorInstalled) {
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = "Locked: download PP-OCRv3 Mobile Detector first to enable.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                }
                                if (pack.category == OnDeviceModelCatalog.PackCategory.NER && isInstalled && !ocrReady) {
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = "Locked: download PP-OCRv3 Detector + 1 OCR script pack to activate.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                }
                            }
                            if (isLangPack) {
                                val switchUnlocked = isInstalled && ocrDetectorInstalled
                                Switch(
                                    checked = switchUnlocked && langEnabled,
                                    enabled = switchUnlocked,
                                    modifier = Modifier.alpha(if (switchUnlocked) 1f else 0.45f),
                                    onCheckedChange = { checked ->
                                        if (switchUnlocked) {
                                            scope.launch {
                                                val updated = if (checked) {
                                                    prefs.ocrLanguagePacks + langKey
                                                } else {
                                                    prefs.ocrLanguagePacks - langKey
                                                }
                                                app.preferences.setOcrLanguagePacks(updated)
                                            }
                                        }
                                    }
                                )
                            }
                        }

                        if (isDownloading) {
                            val dl = activeDownload!!
                            val animatedProgress by animateFloatAsState(
                                targetValue = dl.progress.coerceIn(0f, 1f),
                                label = "downloadProgress_${pack.id}"
                            )
                            val fileLabel = if (dl.totalFiles > 1) {
                                "File ${dl.fileIndex}/${dl.totalFiles} • ${dl.currentFileName}"
                            } else {
                                dl.currentFileName
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = fileLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (dl.isIndeterminate) "Downloading…" else "${dl.percent}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (dl.isIndeterminate) {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            } else {
                                LinearProgressIndicator(
                                    progress = { animatedProgress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = dl.statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(onClick = { app.modelManager.cancelDownload() }) {
                                    Text("Cancel")
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!isInstalled) {
                                    Button(
                                        onClick = {
                                            app.modelManager.clearError()
                                            app.modelManager.startDownload(pack)
                                        },
                                        enabled = activeDownload == null
                                    ) {
                                        Text("Download (${pack.approxSizeLabel})")
                                    }
                                } else {
                                    if (pack.category == OnDeviceModelCatalog.PackCategory.NER) {
                                        val isActiveNer = ocrReady && prefs.nerModelId == pack.id
                                        val canActivateNer = ocrReady && !isActiveNer
                                        OutlinedButton(
                                            onClick = { scope.launch { app.preferences.setNerModelId(pack.id) } },
                                            enabled = canActivateNer,
                                            modifier = Modifier.alpha(if (ocrReady) 1f else 0.5f)
                                        ) {
                                            Text(
                                                when {
                                                    !ocrReady -> "Requires OCR"
                                                    isActiveNer -> "Active NER"
                                                    else -> "Use this NER"
                                                }
                                            )
                                        }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    IconButton(onClick = {
                                        app.modelManager.deletePack(pack.id)
                                        app.screenshotScreener.releaseAll()
                                        val remaining = app.modelManager.installedPackIds.value
                                        if (!com.shroud.crossprofile.screening.OnDeviceModelManager.canRunScreening(remaining) &&
                                            prefs.onDeviceScreeningEnabled
                                        ) {
                                            scope.launch { app.preferences.setOnDeviceScreeningEnabled(false) }
                                        }
                                    }) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = "Delete pack",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}
