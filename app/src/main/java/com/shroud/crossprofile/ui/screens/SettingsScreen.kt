package com.shroud.crossprofile.ui.screens

import com.shroud.crossprofile.ui.components.CrossProfileIcons

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.core.model.SearchEngine
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.model.ThemeMode
import com.shroud.crossprofile.core.preferences.UserPreferences
import com.shroud.crossprofile.platform.SocialPlatformDetector
import com.shroud.crossprofile.ui.components.ExpressiveSectionHeader
import com.shroud.crossprofile.ui.components.ExpressiveSettingCard
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    app: CrossProfileApp,
    prefs: UserPreferences,
    onOpenProviders: () -> Unit,
    onOpenBubble: () -> Unit,
    onOpenOnDeviceModels: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val configured by app.credentialStore.configuredProviders.collectAsState()
    var showWipeDialog by remember { mutableStateOf(false) }
    var permissionRefreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showWipeDialog) {
        AlertDialog(
            onDismissRequest = { showWipeDialog = false },
            title = { Text("Delete all keys & history?") },
            text = { Text("This removes your encrypted Gemini and DeepSeek API keys and deletes all local identification history.") },
            confirmButton = {
                TextButton(onClick = {
                    app.credentialStore.clearAll()
                    com.shroud.crossprofile.core.util.ImageUtils.clearHistoryThumbnails(app.filesDir)
                    scope.launch { app.historyRepository.clearAll() }
                    showWipeDialog = false
                }) {
                    Text("Delete all", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showWipeDialog = false }) { Text("Cancel") }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineLarge
                )
                Text(
                    text = "Configure AI providers, triggers, theme, and privacy.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item { ExpressiveSectionHeader(title = "Core Configuration") }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ExpressiveSettingCard(
                    icon = CrossProfileIcons.AutoAwesome,
                    title = "AI Providers & Keys",
                    subtitle = "Active: ${prefs.selectedProvider.displayName} (${prefs.activeModelId()}) • ${configured.size}/2 configured",
                    onClick = onOpenProviders
                )
                ExpressiveSettingCard(
                    icon = CrossProfileIcons.BubbleChart,
                    title = "Floating Bubble",
                    subtitle = if (prefs.bubbleSettings.enabled) "Enabled • draggable overlay" else "Disabled",
                    onClick = onOpenBubble
                )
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
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                CrossProfileIcons.TravelExplore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                "Fallback Search Engine",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = if (prefs.searchEngine == SearchEngine.GOOGLE) {
                                "Used only as a fallback when Wikidata & native username/link-in-bio pivots don't return enough verified matches. Scrapes Google Search in-app across all platforms."
                            } else {
                                "Used only as a fallback when Wikidata & native username/link-in-bio pivots don't return enough verified matches. Scrapes Brave Search in-app across all platforms."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SearchEngine.entries.forEach { engine ->
                                FilterChip(
                                    selected = prefs.searchEngine == engine,
                                    onClick = { scope.launch { app.preferences.setSearchEngine(engine) } },
                                    label = { Text(engine.displayName, maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
                ExpressiveSettingCard(
                    icon = CrossProfileIcons.TravelExplore,
                    title = "Show full pipeline in foreground",
                    subtitle = if (prefs.showPipelineInForeground) {
                        "ON: Displays the live Processing screen and embedded ${prefs.searchEngine.displayName} browser."
                    } else {
                        "OFF (default): Runs the entire pipeline silently in the background via notifications."
                    },
                    badgeText = if (prefs.showPipelineInForeground) "Foreground" else "Background",
                    badgePositive = true,
                    onClick = {
                        scope.launch { app.preferences.setShowPipelineInForeground(!prefs.showPipelineInForeground) }
                    },
                    trailing = {
                        Switch(
                            checked = prefs.showPipelineInForeground,
                            onCheckedChange = {
                                scope.launch { app.preferences.setShowPipelineInForeground(it) }
                            }
                        )
                    }
                )
                val installedOnDevice by app.modelManager.installedPackIds.collectAsState()
                val screeningReady = com.shroud.crossprofile.screening.OnDeviceModelManager.canRunScreening(installedOnDevice)

                ExpressiveSettingCard(
                    icon = CrossProfileIcons.AutoAwesome,
                    title = "Multi-Detection",
                    subtitle = if (prefs.multiDetectionEnabled) {
                        "ON: Detects unlimited visible names & public figures (in concurrent waves of 6) and shows matching profiles across Instagram, Facebook, YouTube, TikTok, X & more."
                    } else {
                        "OFF (default): Focuses on the primary profile (FB ⇄ IG auto-open + extra handles minimized in bubble)."
                    },
                    badgeText = if (prefs.multiDetectionEnabled) "On" else "Off",
                    badgePositive = prefs.multiDetectionEnabled,
                    onClick = {
                        scope.launch { app.preferences.setMultiDetectionEnabled(!prefs.multiDetectionEnabled) }
                    },
                    trailing = {
                        Switch(
                            checked = prefs.multiDetectionEnabled,
                            onCheckedChange = {
                                scope.launch { app.preferences.setMultiDetectionEnabled(it) }
                            }
                        )
                    }
                )
                ExpressiveSettingCard(
                    icon = CrossProfileIcons.ImageSearch,
                    title = "On-Device Screenshot Screening",
                    subtitle = if (screeningReady) {
                        "Saves unnecessary AI token usage when triggering from apps other than Facebook/Instagram."
                    } else {
                        "Download YuNet Face (0.23 MB), YOLO11n Person, or PP-OCRv3 Detector + a script pack first to unlock."
                    },
                    enabled = screeningReady,
                    badgeText = when {
                        !screeningReady -> "Models needed"
                        prefs.onDeviceScreeningEnabled -> "On"
                        else -> "Off"
                    },
                    badgePositive = screeningReady && prefs.onDeviceScreeningEnabled,
                    onClick = {
                        if (screeningReady) {
                            scope.launch { app.preferences.setOnDeviceScreeningEnabled(!prefs.onDeviceScreeningEnabled) }
                        }
                    },
                    trailing = {
                        Switch(
                            checked = screeningReady && prefs.onDeviceScreeningEnabled,
                            enabled = screeningReady,
                            onCheckedChange = { wantOn ->
                                if (screeningReady) {
                                    scope.launch { app.preferences.setOnDeviceScreeningEnabled(wantOn) }
                                }
                            }
                        )
                    }
                )
                ExpressiveSettingCard(
                    icon = CrossProfileIcons.Layers,
                    title = "Manage On-Device Models",
                    subtitle = "${installedOnDevice.size} ONNX pack(s) installed (YuNet, YOLO11n, PP-OCR, Multilingual NER).",
                    onClick = onOpenOnDeviceModels
                )
            }
        }

        item { ExpressiveSectionHeader(title = "Custom App Packages") }

        item {
            CustomPackagesCard(
                facebookPackage = prefs.customFacebookPackage,
                instagramPackage = prefs.customInstagramPackage,
                onSaveFacebook = { pkg ->
                    scope.launch { app.preferences.setCustomPackageName(SocialPlatform.FACEBOOK, pkg) }
                },
                onSaveInstagram = { pkg ->
                    scope.launch { app.preferences.setCustomPackageName(SocialPlatform.INSTAGRAM, pkg) }
                }
            )
        }

        item { ExpressiveSectionHeader(title = "Appearance (Material 3 Expressive)") }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(CrossProfileIcons.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Theme mode", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = prefs.themeMode == mode,
                                onClick = { scope.launch { app.preferences.setThemeMode(mode) } },
                                label = { Text(mode.label, maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Dynamic color", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Match Material You colors from your wallpaper.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = prefs.useDynamicColor,
                                onCheckedChange = { scope.launch { app.preferences.setDynamicColor(it) } }
                            )
                        }
                    }
                }
            }
        }

        item { ExpressiveSectionHeader(title = "Permissions & System") }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val a11yOn = remember(permissionRefreshTick) {
                    SocialPlatformDetector.isAccessibilityServiceEnabled(context)
                }
                ExpressiveSettingCard(
                    icon = CrossProfileIcons.Radar,
                    title = "Accessibility Platform Detector",
                    subtitle = "Detects com.facebook.katana, com.facebook.lite, com.instagram.android, com.instagram.lite.",
                    badgeText = if (a11yOn) "On" else "Off",
                    badgePositive = a11yOn,
                    onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }
                )

                val usageOn = remember(permissionRefreshTick) {
                    SocialPlatformDetector.hasUsageStatsPermission(context)
                }
                ExpressiveSettingCard(
                    icon = CrossProfileIcons.Security,
                    title = "Usage Access",
                    subtitle = "Optional fallback for foreground app detection when AccessibilityService is off.",
                    badgeText = if (usageOn) "On" else "Optional",
                    badgePositive = usageOn,
                    onClick = {
                        val pkgIntent = Intent(
                            Settings.ACTION_USAGE_ACCESS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)
                        )
                        if (runCatching { context.startActivity(pkgIntent) }.isFailure) {
                            runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                        }
                    }
                )

                ExpressiveSettingCard(
                    icon = Icons.Rounded.Notifications,
                    title = "Notification Settings",
                    subtitle = "Required for foreground service & pipeline status notifications.",
                    onClick = {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                        runCatching { context.startActivity(intent) }
                    }
                )
            }
        }

        item { ExpressiveSectionHeader(title = "Privacy & About") }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ExpressiveSettingCard(
                    icon = CrossProfileIcons.DeleteForever,
                    title = "Wipe Keys & History",
                    subtitle = "Permanently deletes encrypted API keys and Room identification history.",
                    iconContainerColor = MaterialTheme.colorScheme.errorContainer,
                    iconTint = MaterialTheme.colorScheme.onErrorContainer,
                    onClick = { showWipeDialog = true }
                )
                ExpressiveSettingCard(
                    icon = Icons.Rounded.Info,
                    title = "About CrossProfile",
                    subtitle = "Architecture, OSINT engines, open-source credits, and version ${com.shroud.crossprofile.BuildConfig.VERSION_NAME}.",
                    onClick = onOpenAbout
                )
            }
        }

        // Bottom-left Open-Source Credits & Attribution block
        item {
            Spacer(Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = "CrossProfile v${com.shroud.crossprofile.BuildConfig.VERSION_NAME} • Open Source (MIT)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Credits & Data Sources: Wikidata (CC0 1.0) • Maigret & Sherlock rule patterns (MIT) • ClearURLs tracking rules • OpenCV Zoo YuNet (MIT) • PaddleOCR PP-OCRv3 (Apache 2.0) • ONNX Runtime (MIT) • OkHttp (Apache 2.0) • Jsoup (MIT)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun CustomPackagesCard(
    facebookPackage: String,
    instagramPackage: String,
    onSaveFacebook: (String) -> Unit,
    onSaveInstagram: (String) -> Unit
) {
    var fbDraft by remember(facebookPackage) { mutableStateOf(facebookPackage) }
    var igDraft by remember(instagramPackage) { mutableStateOf(instagramPackage) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Redirect Facebook or Instagram profile links to a custom Android package name (leave blank to use the default app).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = fbDraft,
                onValueChange = { fbDraft = it },
                label = { Text("Facebook package name") },
                placeholder = { Text("Default: com.facebook.katana") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onSaveFacebook(fbDraft.trim()) },
                    enabled = fbDraft.trim() != facebookPackage
                ) {
                    Text("Save FB")
                }
                if (facebookPackage.isNotEmpty() || fbDraft.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            fbDraft = ""
                            onSaveFacebook("")
                        }
                    ) {
                        Text("Reset")
                    }
                }
            }

            OutlinedTextField(
                value = igDraft,
                onValueChange = { igDraft = it },
                label = { Text("Instagram package name") },
                placeholder = { Text("Default: com.instagram.android") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onSaveInstagram(igDraft.trim()) },
                    enabled = igDraft.trim() != instagramPackage
                ) {
                    Text("Save IG")
                }
                if (instagramPackage.isNotEmpty() || igDraft.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            igDraft = ""
                            onSaveInstagram("")
                        }
                    ) {
                        Text("Reset")
                    }
                }
            }
        }
    }
}
