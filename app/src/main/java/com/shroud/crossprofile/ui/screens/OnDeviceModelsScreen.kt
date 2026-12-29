package com.shroud.crossprofile.ui.screens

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
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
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
    var errorBanner by remember { mutableStateOf<String?>(null) }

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
                            }
                            if (isLangPack && isInstalled) {
                                Switch(
                                    checked = langEnabled,
                                    onCheckedChange = { checked ->
                                        scope.launch {
                                            val updated = if (checked) {
                                                prefs.ocrLanguagePacks + langKey
                                            } else {
                                                prefs.ocrLanguagePacks - langKey
                                            }
                                            app.preferences.setOcrLanguagePacks(updated)
                                        }
                                    }
                                )
                            }
                        }

                        if (isDownloading) {
                            LinearWavyProgressIndicator(
                                progress = { activeDownload?.progress ?: 0f },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = activeDownload?.statusText.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!isInstalled) {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                errorBanner = null
                                                val res = app.modelManager.downloadPack(pack)
                                                res.onFailure {
                                                    errorBanner = "Download failed for ${pack.displayName}: ${it.message}"
                                                }
                                            }
                                        },
                                        enabled = activeDownload == null
                                    ) {
                                        Text("Download (${pack.approxSizeLabel})")
                                    }
                                } else {
                                    if (pack.category == OnDeviceModelCatalog.PackCategory.NER) {
                                        val isActiveNer = prefs.nerModelId == pack.id
                                        OutlinedButton(
                                            onClick = { scope.launch { app.preferences.setNerModelId(pack.id) } },
                                            enabled = !isActiveNer
                                        ) {
                                            Text(if (isActiveNer) "Active NER" else "Use this NER")
                                        }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    IconButton(onClick = {
                                        app.modelManager.deletePack(pack.id)
                                        app.screenshotScreener.releaseAll()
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
