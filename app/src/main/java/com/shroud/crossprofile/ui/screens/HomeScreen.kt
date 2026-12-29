package com.shroud.crossprofile.ui.screens

import com.shroud.crossprofile.ui.components.CrossProfileIcons

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.R
import com.shroud.crossprofile.core.model.IdentificationOutcome
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.model.TriggerSource
import com.shroud.crossprofile.core.preferences.UserPreferences
import com.shroud.crossprofile.core.util.ImageUtils
import com.shroud.crossprofile.core.util.UsernameValidator
import com.shroud.crossprofile.data.db.IdentificationEntity
import com.shroud.crossprofile.pipeline.PipelineController
import com.shroud.crossprofile.platform.CrossProfileAccessibilityService
import com.shroud.crossprofile.platform.ProfileLauncher
import com.shroud.crossprofile.platform.SocialPlatformDetector
import com.shroud.crossprofile.trigger.CrossProfileTileService
import com.shroud.crossprofile.ui.components.DirectionBadge
import com.shroud.crossprofile.ui.components.ExpressiveSectionHeader
import com.shroud.crossprofile.ui.components.ExpressiveSettingCard
import com.shroud.crossprofile.ui.components.StatusPill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    app: CrossProfileApp,
    prefs: UserPreferences,
    onOpenProviders: () -> Unit,
    onOpenBubble: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenProcessing: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val configuredProviders by app.credentialStore.configuredProviders.collectAsState()
    val rawRecentHistory by app.historyRepository.observeRecent(20).collectAsState(initial = emptyList())
    val recentHistory = remember(rawRecentHistory) {
        rawRecentHistory
            .distinctBy { it.thumbnailPath?.takeIf(String::isNotBlank) ?: "id:${it.id}" }
            .take(5)
    }
    val a11yConnected by CrossProfileAccessibilityService.isConnected.collectAsState()
    val testResults by app.providerManager.lastTestResults.collectAsState()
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

    val isProviderConfigured = prefs.selectedProvider in configuredProviders
    val providerTest = testResults[prefs.selectedProvider]
    val hasOverlay = remember(permissionRefreshTick) { Settings.canDrawOverlays(context) }
    val a11yEnabled = remember(a11yConnected, permissionRefreshTick) {
        a11yConnected || SocialPlatformDetector.isAccessibilityServiceEnabled(context)
    }
    val usageGranted = remember(permissionRefreshTick) {
        SocialPlatformDetector.hasUsageStatsPermission(context)
    }

    val screenshotPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?.let { ImageUtils.recompressBytes(it, maxDimension = 960, quality = 68) }
                }.getOrNull()
            }
            if (bytes != null && bytes.size > 1_000) {
                app.pipeline.startWithScreenshot(
                    screenshotBytes = bytes,
                    triggerSource = TriggerSource.MANUAL_IMAGE_PICK,
                    platformHint = null
                )
            } else {
                Toast.makeText(context, "Could not read selected image.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header row (Settings button removed — accessible via bottom navigation bar)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "CrossProfile",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Cross-platform social profile & celebrity finder",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Expressive Hero Card
        item {
            val heroBrush = Brush.linearGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.secondaryContainer
                )
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(30.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(heroBrush)
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            text = "${prefs.selectedProvider.shortName} • ${prefs.activeModelId()}",
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            icon = CrossProfileIcons.AutoAwesome
                        )
                        StatusPill(
                            text = when {
                                !isProviderConfigured -> "Key needed"
                                providerTest?.success == true -> "Verified"
                                providerTest?.success == false -> "Check key"
                                else -> "Configured"
                            },
                            containerColor = if (isProviderConfigured && providerTest?.success != false) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            contentColor = if (isProviderConfigured && providerTest?.success != false) {
                                MaterialTheme.colorScheme.onSecondary
                            } else {
                                MaterialTheme.colorScheme.onError
                            }
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                CrossProfileIcons.SwapHoriz,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "One tap. Wikidata & Pivots.\nFallback: ${prefs.searchEngine.displayName}.",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Finds official FB, IG, YouTube, TikTok, X & more via Wikidata & native pivots first — falling back to ${prefs.searchEngine.displayName} only when needed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                if (!isProviderConfigured) {
                                    onOpenProviders()
                                } else {
                                    screenshotPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(
                                CrossProfileIcons.ImageSearch,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isProviderConfigured) "Run screenshot" else "Set API key",
                                maxLines = 1
                            )
                        }
                        FilledTonalButton(
                            onClick = { requestAddQuickSettingsTile(context) }
                        ) {
                            Icon(
                                CrossProfileIcons.DashboardCustomize,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Add Tile")
                        }
                    }
                }
            }
        }

        // Setup status cards (Profile Opened / active-run banner removed from Home)
        item {
            ExpressiveSectionHeader(title = "Setup & Triggers")
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ExpressiveSettingCard(
                    icon = CrossProfileIcons.AutoAwesome,
                    title = "AI Provider",
                    subtitle = "${prefs.selectedProvider.displayName} • ${prefs.activeModelId()} (both AI calls use this provider)",
                    badgeText = if (isProviderConfigured) "Ready" else "Missing key",
                    badgePositive = isProviderConfigured,
                    onClick = onOpenProviders
                )

                ExpressiveSettingCard(
                    icon = CrossProfileIcons.BubbleChart,
                    title = "Floating Bubble",
                    subtitle = if (!hasOverlay) {
                        "Grant overlay permission to float CrossProfile over FB & IG."
                    } else if (prefs.bubbleSettings.enabled) {
                        "Active • ${prefs.bubbleSettings.sizeDp.toInt()}dp • ${(prefs.bubbleSettings.opacity * 100).toInt()}% opacity"
                    } else {
                        "Overlay permitted — currently turned off."
                    },
                    badgeText = when {
                        !hasOverlay -> "Permission"
                        prefs.bubbleSettings.enabled -> "On"
                        else -> "Off"
                    },
                    badgePositive = hasOverlay && prefs.bubbleSettings.enabled,
                    onClick = onOpenBubble
                )

                ExpressiveSettingCard(
                    icon = CrossProfileIcons.Radar,
                    title = "Direct Capture & Auto-Detection",
                    subtitle = when {
                        a11yEnabled -> "Active: popup-free direct screenshot, FB/IG auto-detection & 1.5s Back guard."
                        usageGranted -> "Usage Access enabled (enable Accessibility for popup-free screenshots & Back guard)."
                        else -> "Enable AccessibilityService for direct screenshots (no screen-capture popup) and FB/IG detection."
                    },
                    badgeText = if (a11yEnabled) "Direct" else "Setup",
                    badgePositive = a11yEnabled,
                    onClick = {
                        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        runCatching { context.startActivity(intent) }
                    }
                )
            }
        }

        // Recent Activity
        item {
            ExpressiveSectionHeader(
                title = "Recent Identifications",
                trailing = {
                    if (recentHistory.isNotEmpty()) {
                        TextButton(onClick = onOpenHistory) {
                            Text("See all")
                        }
                    }
                }
            )
        }

        if (recentHistory.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    CrossProfileIcons.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "No identifications yet",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Open a Facebook or Instagram profile and tap the CrossProfile tile or bubble.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(recentHistory, key = { it.id }) { entry ->
                RecentHistoryCard(
                    entry = entry,
                    onOpen = {
                        val (destPlatform, _) = SocialPlatform.parseStorageKey(entry.destinationPlatform)
                        val url = entry.destinationUrl
                        val username = entry.destinationUsername
                        if (!url.isNullOrBlank() || !username.isNullOrBlank()) {
                            UsernameValidator.validateAndBuild(username, destPlatform, directUrl = url)?.let { target ->
                                ProfileLauncher.launch(context, target, customPackageName = prefs.customPackageFor(destPlatform))
                            }
                        }
                    }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun RecentHistoryCard(
    entry: IdentificationEntity,
    onOpen: () -> Unit
) {
    val (srcP, srcC) = SocialPlatform.parseStorageKey(entry.sourcePlatform)
    val (dstP, dstC) = SocialPlatform.parseStorageKey(entry.destinationPlatform)
    val srcShort = srcC?.take(4)?.uppercase() ?: srcP.shortName
    val dstShort = dstC?.take(4)?.uppercase() ?: dstP.shortName
    val outcome = runCatching { IdentificationOutcome.valueOf(entry.outcome) }.getOrNull()
    val dateFormatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val timeStr = remember(entry.timestampMs, dateFormatter) { dateFormatter.format(Date(entry.timestampMs)) }

    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = entry.personName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    DirectionBadge(srcShort, dstShort)
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = buildString {
                        if (!entry.destinationUsername.isNullOrBlank()) append("@${entry.destinationUsername} • ")
                        append("${entry.aiProvider} • $timeStr")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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

private fun requestAddQuickSettingsTile(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val sbm = context.getSystemService(StatusBarManager::class.java)
        if (sbm != null) {
            sbm.requestAddTileService(
                ComponentName(context, CrossProfileTileService::class.java),
                context.getString(R.string.app_name),
                Icon.createWithResource(context, R.drawable.ic_qs_crossprofile),
                context.mainExecutor
            ) { result ->
                val msg = when (result) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "CrossProfile tile added!"
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "CrossProfile tile is already in Quick Settings."
                    else -> "You can add CrossProfile manually from Quick Settings edit."
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
            return
        }
    }
    Toast.makeText(
        context,
        "Swipe down Quick Settings, tap Edit, and drag CrossProfile into your tiles.",
        Toast.LENGTH_LONG
    ).show()
}
