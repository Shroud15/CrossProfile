# Changelog

All notable changes to **CrossProfile** are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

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
