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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shroud.crossprofile.BuildConfig

@Composable
fun AboutScreen(onBack: () -> Unit) {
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
                Column {
                    Text("About CrossProfile", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "${BuildConfig.APPLICATION_ID} • v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            InfoCard(
                title = "Core Architecture (OSINT-First)",
                body = "1. Trigger via Quick Settings Tile, Floating Bubble, or Screenshot Picker on any app or screen.\n" +
                    "2. Direct popup-free screenshot via AccessibilityService (Android 11+) with MediaProjection fallback (Android 9–10).\n" +
                    "3. Automatic core swap detection (Facebook, FB Lite, Instagram, IG Lite) or universal any-screen mode.\n" +
                    "4. AI Call 1 (selected provider) extracts the profile name (or unlimited people & celebrities in concurrent waves of 6).\n" +
                    "5. Primary Tool 1 — Wikidata Knowledge Graph (CC0 1.0): resolves verified official handles across Instagram, Facebook, YouTube, TikTok, X, Threads, Snapchat, LinkedIn, Reddit, Twitch, Telegram, Bluesky, GitHub, Pinterest, Spotify, IMDb, Wikipedia & websites with zero CAPTCHAs.\n" +
                    "6. Primary Tool 2 — Native Kotlin Username Pivot & Link-in-Bio Crawler (MIT Maigret/Sherlock patterns): checks public handles and extracts rel=\"me\" / JSON-LD sameAs links.\n" +
                    "7. Strict Fallback ONLY when needed: loads Google Search or Brave Search in WebView with multi-platform keywords, scrapes rendered DOM/HTML/text/screenshot, and sends it to AI Call 2 (same provider & model) with a global system prompt extracting ALL worldwide platforms.\n" +
                    "8. Strict URL validation + tracking-param cleanup opens native apps or shows every match ranked in the floating bubble."
            )
        }

        item {
            InfoCard(
                title = "Open-Source Credits & Data Sources",
                body = "• Wikidata Entity & Social Graph — CC0 1.0 Public Domain\n" +
                    "• Maigret (soxoj/maigret) & Sherlock (sherlock-project/sherlock) username rules — MIT License\n" +
                    "• ClearURLs tracking parameter cleanup rules — LGPL-3.0 pattern\n" +
                    "• OpenCV Zoo YuNet Face Detector — MIT License\n" +
                    "• PaddleOCR / PP-OCRv3 Mobile — Apache License 2.0\n" +
                    "• ONNX Runtime Android & Jsoup — MIT License\n" +
                    "• OkHttp, AndroidX, Jetpack Compose & Kotlin — Apache License 2.0"
            )
        }

        item {
            InfoCard(
                title = "Honest Platform & Service Limitations",
                body = "• Android 9–10 MediaProjection: Older Android versions require explicit consent per capture session. Android 11+ uses AccessibilityService.takeScreenshot() without popups.\n" +
                    "• Search Engine Verification: If Google Search or Brave Search presents a bot check or consent screen, CrossProfile opens the embedded WebView so you can verify directly. It never bypasses CAPTCHAs.\n" +
                    "• DeepSeek Vision: Uses DeepSeek's official multimodal 'deepseek-flash' endpoint. Text-only models (such as 'deepseek-v4-pro') are explicitly blocked rather than simulated.\n" +
                    "• Client-side API Keys: Keys are AES-256-GCM encrypted in Android Keystore, but for wide public distribution a backend proxy is recommended."
            )
        }

        item {
            InfoCard(
                title = "Privacy",
                body = "• Compressed local screenshots and search metadata are saved in private app storage for History viewing (excluded from cloud backups and deleted when entries are deleted or history is cleared).\n" +
                    "• AccessibilityService is restricted strictly to window package names (`canRetrieveWindowContent=\"false\"`).\n" +
                    "• Cloud backup and device transfer of preferences and database are disabled."
            )
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
