# Changelog

All notable changes to **CrossProfile** are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.1.0] — 2026-12-29

### Added
- **Worldwide Multi-Platform Profile Discovery:** Expanded beyond Facebook & Instagram to support **YouTube, TikTok, X (Twitter), Threads, Snapchat, LinkedIn, Reddit, Twitch, Telegram, Bluesky, GitHub, Pinterest, Spotify, IMDb, Wikipedia, Official Websites**, and any **Other** platform worldwide (with per-platform signature colors in the floating results bubble).
- **OSINT-First Primary Engine — Wikidata Knowledge Graph (CC0 1.0):** Automatically resolves verified official social handles (`P2003`, `P2013`, `P11245`, `P2397`, `P7085`, `P2002`, `P11892`, `P2984`, `P6634`, `P4265`, `P5797`, `P3789`, `P12361`, `P2037`, `P3836`, `P1902`, `P345`, `P856`, plus English Wikipedia sitelinks) with zero CAPTCHAs and zero search-engine hits.
- **OSINT-First Primary Engine — Native Kotlin Username Pivot & Link-in-Bio Crawler:** Uses curated MIT Maigret/Sherlock endpoint patterns (Bluesky, GitHub, Reddit, YouTube, TikTok, Telegram, Twitch, Pinterest, plus automatic Linktree expansion) and crawls official websites for IndieWeb `rel="me"`, JSON-LD `sameAs`, and social anchors.
- **Strict Fallback Web Search + Global Stage-2 System Prompts:** Google Search / Brave Search WebView scraping and AI Call 2 now run **only** when Wikidata and native pivots return insufficient matches. Fallback search queries target all social platforms, and both **Gemini** (`systemInstruction`) and **DeepSeek** (`role: "system"`) use a unified global system prompt extracting up to 20 verified profiles across all platforms worldwide.
- **Tracking-Parameter Cleanup (`UrlSanitizer`):** Automatically strips `fbclid`, `igsh`, `igshid`, `mibextid`, `si`, `utm_*`, and related tracking params while preserving essential IDs (e.g. `facebook.com/profile.php?id=`).
- **Settings Bottom-Left Credits & About Screen Attribution:** Added clean open-source credits for Wikidata, Maigret/Sherlock patterns, ClearURLs rules, OpenCV Zoo YuNet, PaddleOCR, ONNX Runtime, OkHttp, and Jsoup.
- **Expanded JVM Unit Test Suite:** Added tests covering Wikidata parsing, Link-in-Bio `rel="me"`/`sameAs` extraction, URL sanitization, global platform validation, multi-platform search queries, global Stage-2 AI JSON parsing, and strict fallback gating.

### Changed
- Single-profile FB ⇄ IG mode (Multi-Detection off) still auto-opens the opposite app directly, and parks the floating results bubble minimized on the screen edge whenever additional platforms (YouTube, TikTok, X, etc.) are also found.
- `AndroidManifest.xml` `<queries>` expanded for native app deep-linking across YouTube, TikTok, X, Threads, Snapchat, LinkedIn, Reddit, Twitch, Telegram, Bluesky, GitHub, Pinterest, Spotify, IMDb, and Wikipedia.
- `HistoryScreen`, `HomeScreen`, and `ProcessingScreen` now reopen links across all global and custom `OTHER:*` platforms safely.

## [1.0.0] — 2026-12-29

### Added
- **Bidirectional Facebook ⇄ Instagram Lookup:** With Multi-Detection off, tapping on Facebook automatically opens Instagram (and vice versa). Supports Facebook, FB Lite, Instagram, IG Lite, and custom package overrides via `AccessibilityService` (`canRetrieveWindowContent="false"`) with `UsageStatsManager` fallback.
- **Any-Screen People & Celebrity Detection:** Trigger from **any** app or screen on the device (not limited to FB/IG) via the floating bubble or top Quick Settings tile to recognize who is on screen (even without text) and pop up their Facebook & Instagram handles.
- **Multi-Detection & Floating Results Bubble:** Detects up to 6 distinct people or celebrities per screen and renders matching FB & IG handles — ranked from highest confidence down to lower-confidence alternatives — in a dark-mode-aware, edge-snapping Messenger-style squircle bubble with a notification Dismiss action.
- **Embedded Google Search & Brave Search WebView:** Scrapes the real websites in both Foreground and Background modes (no commercial search APIs), including modern Google Search encrypted `/goto?url=` card & citation pill synthesis, SearchGuard bootstrap loading detection, multi-level DOM/HTML/text/screenshot fallbacks, and honest interactive verification hand-off.
- **Independent BYOK AI Vision Providers:** Supports **Google Gemini** (`gemini-3.5-flash-lite` default, live model discovery, thought-part filtering, same-provider failover) and **DeepSeek** (`deepseek-flash` inline base64 vision with cancellable requests). Both AI calls always use the exact same provider and model.
- **Unified Triggers & Direct Capture:** Quick Settings Tile, customizable draggable Floating Bubble, and manual Home screenshot picker. Uses Android 11+ `AccessibilityService.takeScreenshot()` (with Android 9–10 `MediaProjection` fallback) and a 1.5s accidental Back-button guard.
- **Local History & Full-Screen Screenshot Viewer:** Searchable Room v2 history saving legible compressed local screenshots (≤ 1080px), full-screen **Search Details** cards, pinch/double-tap zoomable full-screen screenshot viewer, and reference-safe file deletion.
- **Optional On-Device ONNX Screening:** Modular downloads for YuNet face (`0.23 MB`), YOLO11n person (with YOLOv8n mirror fallback), PP-OCRv3 mobile detector (`2.4 MB`) + per-script recognizers, and quantized multilingual NER (`riidact` / `Xenova` INT8).
- **Material 3 Expressive UI:** Jetpack Compose with `MaterialExpressiveTheme`, `MotionScheme.expressive()`, dynamic color, wavy progress indicators, and Light/Dark/System themes.
- **Production FOSS Release Infrastructure:** Dedicated 4,096-bit RSA release signing, stripped Google Play `DEPENDENCY_INFO_BLOCK`, automated GitHub Actions CI/Release with `SHA256SUMS.txt`, Fastlane metadata, and GitHub Pages landing site.
