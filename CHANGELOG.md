# Changelog

All notable changes to **CrossProfile** are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.1.0] — 2026-12-30

### Added
- **Unlimited Multi-Detection in Concurrent Waves of 6:** Removed the previous 6-person cap in `JsonExtractionParser` (`buildFirstStageMultiPrompt`, `parseFirstStageMulti`), expanded `DeepSeekProvider` `max_tokens` to `4096`, and refactored `IdentificationPipeline` to process unlimited people per screenshot cleanly in non-overlapping `chunked(6)` concurrent waves.
- **Live Animated Branching Pipeline (`PipelineFlowDiagram.kt`):** Visualizes the run from a single top trunk (`Screenshot → AI Call 1 → Branch (N)`) splitting into labeled per-person paths in waves of 6, with isolated Material 3 theme-matched **OSINT** (top) vs **Google/Brave Fallback** (bottom) lanes, liquid/particle flow animations, OSINT-miss backtrack animations, and a unified merge node (`Merge → Validate & Rank → Bubble / App`).
- **One-Card-Per-Screenshot History & Full Pipeline Replay (Room v3):** Added `pipelineSnapshotJson` (`PipelineSnapshot`) via non-destructive `MIGRATION_2_3`. Each screenshot now saves **one single History card** (legacy duplicate rows collapse automatically in UI). Tapping any card opens the exact full `PipelineDetailContent` screen with branching diagram, OSINT/fallback summary, all discovered usernames grouped by person, diagnostics, 12-stage timeline, and pinch-to-zoom (`1x–5x`) / double-tap screenshot viewer.
- **Worldwide Multi-Platform Profile Discovery (18+ Platforms):** Supports **Instagram, Facebook, YouTube, TikTok, X (Twitter), Threads, Snapchat, LinkedIn, Reddit, Twitch, Telegram, Bluesky, GitHub, Pinterest, Spotify, IMDb, Wikipedia, Official Websites**, and custom `OTHER` websites with per-platform signature colors in the floating results bubble.
- **OSINT-First Primary Engine — Wikidata Knowledge Graph (CC0 1.0):** Resolves verified official social handles (`P2003`, `P2013`, `P11245`, `P2397`, `P7085`, `P2002`, `P11892`, `P2984`, `P6634`, `P4265`, `P5797`, `P3789`, `P12361`, `P2037`, `P3836`, `P1902`, `P345`, `P856`, plus English Wikipedia sitelinks) with zero API key and zero CAPTCHAs.
- **OSINT-First Primary Engine — Native Kotlin Username Pivot & Link-in-Bio Crawler:** Curated MIT Maigret/Sherlock endpoint patterns (Bluesky, GitHub, Reddit, YouTube, TikTok, Telegram, Twitch, Pinterest, plus Linktree expansion) and official-website crawling for IndieWeb `rel="me"`, JSON-LD `sameAs`, and outbound social anchors.
- **Strict Fallback Web Search + Global Stage-2 System Prompts:** `GlobalOsintResolver.needsSearchFallback` ensures Google Search / Brave Search WebView scraping and AI Call 2 **strictly bypass** whenever verified social handles are resolved (excluding bare Wikipedia/Website hits). Fallback searches target all social platforms using unified global system prompts (`systemInstruction` on Gemini, `role: "system"` on DeepSeek) extracting up to 20 verified profiles worldwide.
- **Tracking-Parameter Cleanup (`UrlSanitizer`):** Strips `fbclid`, `igsh`, `igshid`, `mibextid`, `si`, `utm_*`, and related tracking params while preserving essential IDs (`profile.php?id=`).
- **Modular Model Download Progress & Locked Toggles:** Added byte-weighted multi-artifact download progress bars (`approxBytes`, `Accept-Encoding: identity`), cancel support, and manager-owned download coroutines in `OnDeviceModelManager`. Model-dependent toggles (`On-Device Screenshot Screening`, OCR script switches, NER activation) stay dimmed and locked until required packs are downloaded, auto-disabling screening if the last pack is removed.
- **Expanded Credits & Attribution:** Added bottom-left open-source credits in Settings and full data-source notices in About and `THIRD_PARTY_NOTICES.md`.
- **39 JVM Unit Tests:** Expanded `CrossProfileUnitTest.kt` to 39 tests covering Wikidata parsing, Link-in-Bio extraction, `UrlSanitizer`, global platform validation, strict fallback gating, unlimited wave parsing, global Stage-2 prompts, OSINT pipeline stages, weighted model download progress, model dependency gating, `PipelineSnapshot` serialization, and duplicate History row grouping.

### Fixed & Changed
- **Non-Truncating Status Pills & Usage Access Refresh:** Fixed `StatusPill` (`softWrap = false`) and weighted `ExpressiveSettingCard` titles (`Modifier.weight(1f, fill = false)`) so status badges like **On** never truncate to `...`, shortened the card title to `"Usage Access"`, hardened `hasUsageStatsPermission`, and added `ON_RESUME` permission refresh on Settings and Home.
- **Navigation Polish:** Removed the unnecessary top-left back arrow from `ProvidersScreen` and fixed bottom-nav `Home` tab navigation (`popBackStack(Routes.HOME, inclusive = false)`) so tapping **Home** always returns to Home from any screen.
- Single-profile FB ⇄ IG mode (Multi-Detection off) auto-opens the opposite app directly and parks the floating results bubble minimized on the screen edge when extra worldwide platforms are also found.
- `AndroidManifest.xml` `<queries>` expanded for native app deep-linking across global platforms.
- `HistoryScreen`, `HomeScreen`, and `ProcessingScreen` reopen links across all 18+ platforms and deduplicate Home recent history by screenshot thumbnail.
- Overhauled README, GitHub metadata, landing page (`site/index.html`), Fastlane metadata, and full-bleed dark v1.1.0 banner/social-preview graphics (`1600×800`, `1280×640`, `1024×500`).

## [1.0.0] — 2026-12-29

### Added
- **Bidirectional Facebook ⇄ Instagram Lookup:** With Multi-Detection off, tapping on Facebook automatically opens Instagram (and vice versa). Supports Facebook, FB Lite, Instagram, IG Lite, and custom package overrides via `AccessibilityService` (`canRetrieveWindowContent="false"`) with `UsageStatsManager` fallback.
- **Any-Screen People & Celebrity Detection:** Trigger from any app or screen via the floating bubble or top Quick Settings tile to recognize people on screen and pop up their matching Facebook & Instagram handles.
- **Multi-Detection & Floating Results Bubble:** Initial multi-detection mode in a dark-mode-aware, edge-snapping Messenger-style squircle bubble with a notification Dismiss action.
- **Embedded Google Search & Brave Search WebView:** Scrapes the real websites in foreground and background modes with modern Google `/goto?url=` card extraction, SearchGuard stub detection, multi-level DOM/HTML/text/screenshot fallbacks, and honest interactive verification hand-off.
- **Independent BYOK AI Vision Providers:** Supports **Google Gemini** (`gemini-3.5-flash-lite` default, live model discovery, thought-part filtering, same-provider failover) and **DeepSeek** (`deepseek-flash` inline base64 vision).
- **Unified Triggers & Direct Capture:** Quick Settings Tile, draggable Floating Bubble, and Home screenshot picker with Android 11+ `AccessibilityService.takeScreenshot()` (Android 9–10 `MediaProjection` fallback) and 1.5s accidental Back-button guard.
- **Local History & Zoomable Screenshot Viewer:** Searchable Room history, full-screen detail cards, pinch/double-tap zoom viewer, and reference-safe file deletion.
- **Optional On-Device ONNX Screening:** Modular YuNet, YOLO11n/YOLOv8n, PP-OCRv3 + per-script recognizers, and quantized multilingual NER downloads.
- **Production FOSS Release Infrastructure:** Dedicated 4,096-bit RSA release signing, stripped Google Play `DEPENDENCY_INFO_BLOCK`, automated GitHub Actions CI/Release with `SHA256SUMS.txt`, Fastlane metadata, and GitHub Pages landing site.
