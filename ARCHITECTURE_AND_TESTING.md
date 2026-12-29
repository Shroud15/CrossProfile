# CrossProfile — Architecture & Testing Documentation

**Application Name:** `CrossProfile`  
**Application ID / Namespace / Package:** `com.shroud.crossprofile`  
**Version:** `1.1.0` (`versionCode = 2`)  
**UI Framework:** Jetpack Compose + **Material 3 Expressive** (`androidx.compose.material3:material3:1.5.0-alpha12`, `MaterialExpressiveTheme`, `MotionScheme.expressive()`)  
**Min SDK / Target SDK / Compile SDK:** `28` / `36` / `36`

---

## 1. Core Identification Architecture

CrossProfile v1.1.0 runs natively on Android 9.0–16+ (no Termux, Python, or root) using an **OSINT-first, branching-wave** identification architecture. Verified social hits from **Wikidata** and **native Kotlin username/link-in-bio pivots** strictly bypass embedded **Google Search** / **Brave Search** WebView scraping and AI Call 2.

1. **Unified Triggers**: Quick Settings Tile (`CrossProfileTileService`), Floating Bubble (`FloatingBubbleService`), and manual screenshot picker (`HomeScreen`) all invoke `IdentificationPipeline`.
2. **Automatic Platform Detection** (`SocialPlatformDetector`): Recognizes `com.facebook.katana`, `com.facebook.lite`, `com.instagram.android`, `com.instagram.lite`, and user-configured custom package overrides via `CrossProfileAccessibilityService` (`canRetrieveWindowContent="false"`) with hardened `UsageStatsManager` fallback (`hasUsageStatsPermission` checks `MODE_DEFAULT` fallback cleanly, refreshed on `ON_RESUME`).
3. **Screen Capture**:
   - **Android 11+ (API 30+):** Popup-free direct capture via `AccessibilityService.takeScreenshot()` triggered from `DirectScreenshotTrigger`.
   - **Android 9–10 (API 28–29):** Transparent `CaptureConsentActivity` + `ScreenCaptureService` (`foregroundServiceType="mediaProjection"`) fallback via `VirtualDisplay` + `ImageReader`.
4. **Optional On-Device ONNX Screening** (`OnDeviceScreenshotScreener` + `OnDeviceModelManager`): Runs when enabled on non-FB/IG screenshots (skipped on manual image picks). Feature toggles stay locked/dimmed until required dependency packs (`canRunScreening`, `canRunOcr`) are downloaded, and auto-disable if the last required pack is deleted. Downloads use `Accept-Encoding: identity`, byte-weighted multi-artifact progress (`approxBytes`), throttled state updates, manager-owned coroutine scope, and cancel support:
   - **YuNet** face detector (`0.23 MB`, resident) — early exits with `PASS_FACE`.
   - **YOLO11n** person detector (with automatic **YOLOv8n** fallback mirror, resident) — early exits with `PASS_PERSON`.
   - **PP-OCRv3 Mobile** text line detector (`2.4 MB`, resident) + modular on-demand script recognizers, cleaned by `OnDeviceTextFilter`.
   - Quantized multilingual **NER** (`riidact/ner-multilingual` INT8 or `Xenova` DistilBERT NER fallback), loaded on demand, checked strictly for `PER` entities, and immediately closed to free RAM.
5. **AI Call 1** (`AIProvider.extractProfileFromImage` / `extractProfilesFromImage`): Sends the screenshot to the selected provider (`GeminiProvider` or `DeepSeekProvider`) to identify the primary person or **unlimited distinct people/celebrities** (earlier 6-person cap removed; `DeepSeekProvider` uses `max_tokens = 4096`).
6. **Concurrent Waves of 6 & Live Branching Diagram (`PipelineFlowDiagram.kt`)**:
   - `IdentificationPipeline` executes extracted people in non-overlapping `chunked(6)` concurrent waves with live per-person `PersonBranchState` updates.
   - `PipelineFlowDiagram` renders a single top trunk (`Screenshot → AI Call 1 → Branch (N)`) dropping into a diverging left rail, labeled per-person branches grouped by wave, **isolated OSINT (top) vs Google/Brave Fallback (bottom)** pipes with liquid/particle animations and backtrack animation on OSINT miss, converging into one unified ending pipe (`Merge → Validate & Rank → Bubble / App`).
7. **Primary Engine 1 — Wikidata Knowledge Graph** (`WikidataOsintClient`, CC0 1.0): Queries Wikidata (`wbsearchentities` + `wbgetentities`), rejects disambiguation pages, and extracts official handles across 18 properties (`P2003`, `P2013`, `P11245`, `P2397`, `P7085`, `P2002`, `P11892`, `P2984`, `P6634`, `P4265`, `P5797`, `P3789`, `P12361`, `P2037`, `P3836`, `P1902`, `P345`, `P856`) plus English Wikipedia sitelinks.
8. **Primary Engine 2 — Native Kotlin Username Pivot & Link-in-Bio Crawler** (`UsernamePivotClient`): Bounded-concurrency checks across Bluesky, GitHub, Reddit, YouTube, TikTok, Telegram, Twitch, Pinterest, and automatic Linktree expansion (MIT Maigret/Sherlock patterns), plus `rel="me"`, JSON-LD `sameAs`, and outbound social anchor extraction from official websites.
9. **Strict Fallback Gate** (`GlobalOsintResolver.needsSearchFallback`): Google/Brave WebView scraping and AI Call 2 **strictly bypass** whenever Tool 1 + Tool 2 return verified social profiles (excluding bare `WIKIPEDIA`/`WEBSITE` hits in multi/any-screen mode, or requiring the opposite core platform in single FB⇄IG mode).
10. **Fallback Search Browser & Global AI Call 2** (`BraveSearchHostActivity` / `BraveParallelScraper` → `AIProvider.identifyAllSocialProfiles`): Uses `SearchQueryBuilder.buildAllSocialsQuery()` and unified global Stage-2 system prompts (`systemInstruction` on Gemini, `role: "system"` on DeepSeek) extracting up to 20 verified accounts across all 19 `SocialPlatform` types (including custom `OTHER` sites). When **Show full pipeline in foreground** is off, neither the Pipeline screen nor the search browser launches in the foreground unless a CAPTCHA needs solving or overlay permission is missing.
11. **Validation, Tracking Cleanup, Launch & Dynamic Bubble**:
    - `UrlSanitizer` strips tracking parameters (`fbclid`, `igsh`, `igshid`, `mibextid`, `si`, `utm_*`, etc.) while keeping essential IDs (`profile.php?id=`).
    - `UsernameValidator` enforces strict allowlists/regex rules across all 19 `SocialPlatform` types and blocks local/private/unsafe URLs.
    - Single FB/IG mode auto-opens the opposite app (with 1.5s `BackButtonGuard`) and parks `MultiResultsBubbleService` minimized when extra worldwide platforms are also found; Multi-Detection / Any-Screen mode opens the full dynamic bubble immediately.
12. **One-Card-Per-Screenshot Room History (v3)** (`CrossProfileDatabase` + `HistoryRepository`):
    - Non-destructive `MIGRATION_2_3` adds `pipelineSnapshotJson: String?` storing serialized `PipelineSnapshot` (branches, matches, diagnostics, 12 stages).
    - Records **one single row per screenshot run** (and `HistoryScreen` collapses legacy duplicate rows sharing the same `thumbnailPath` into one card; `HomeScreen` deduplicates recent items similarly).
    - Tapping any card opens the reusable full-screen `PipelineDetailContent` view (identical to the foreground Pipeline screen) with grouped discovered usernames, branching diagram, OSINT/fallback summary, and a tappable screenshot preview opening a `1x–5x` pinch/double-tap zoom viewer.
    - Local screenshots live under `filesDir/history_thumbs/` (`<= 1080px`, decoded with power-of-2 downsampling via `ImageUtils.decodeSampledBitmap`) with reference-safe group deletion (`deleteByIds` + `countByThumbnailPath`).

---

## 2. AI Provider Matrix

| Provider | Endpoint | Default Model | Vision Support | Notes |
| --- | --- | --- | --- | --- |
| Google Gemini | `https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent` | `gemini-3.5-flash-lite` | Yes | Key sent in `x-goog-api-key` header. Filters `"thought": true` parts. Supports live model discovery and same-provider failover. |
| DeepSeek | `https://api.deepseek.com/chat/completions` | `deepseek-flash` | Yes (`deepseek-flash`, `deepseek-v4-flash-vision-exp`) | Inline base64 `image_url`, cancellable OkHttp calls, `max_tokens = 4096`. Text-only models (`deepseek-v4-pro`, `deepseek-chat`) are explicitly rejected. |

Both providers share a single configured `OkHttpClient` from `AIProviderManager` (`connectTimeout=12s`, `readTimeout=22s`, `writeTimeout=22s`, `callTimeout=26s`).

---

## 3. Unit Test Coverage (`CrossProfileUnitTest.kt`)

All **39 JVM unit tests** run via `./gradlew :app:testDebugUnitTest`:

- **`UsernameValidator` & `UrlSanitizer`:** Valid IG/FB handles, numeric `profile.php?id=` / `/people/` URLs, reserved paths, unsafe schemes, cross-domain rejection, tracker stripping (`fbclid`, `igsh`, `utm_*`), and all 19 global `SocialPlatform` types.
- **`SearchQueryBuilder`:** Query generation across real `search.brave.com` / `www.google.com` URLs and multi-platform global social queries (zero commercial search APIs).
- **`BravePageClassifier` & `BraveHtmlScraper`:** Brave & Google CAPTCHA/consent detection, `/url?q=` & `/goto?url=` handling, SearchGuard stub detection, hydration decoding, modern Google organic card & citation pill synthesis, and non-false-positive script handling.
- **`GlobalOsintResolver`, `WikidataOsintClient` & `UsernamePivotClient`:** Official global handle extraction, disambiguation page rejection, IndieWeb `rel="me"` / JSON-LD `sameAs` / Link-in-Bio parsing, and strict fallback bypass gating.
- **`ExtractionCompletenessEvaluator` & `JsonExtractionParser`:** Screenshot fallback selection, fence stripping, Stage 1 single & **unlimited multi-detection** parsing, global Stage-2 extraction across all platforms, candidate ordering, and Google/Brave supplemental attribution.
- **`GeminiProvider` / `ModelCatalog`:** Thought-part filtering and honest DeepSeek vision capability flags.
- **`OnDeviceTextFilter` & `OnDeviceModelManager`:** UI noise stripping, multilingual name preservation, byte-weighted multi-artifact download progress calculation, and dependency-chain `canRunScreening` gating.
- **`PipelineStage`, `PipelineSnapshot` & `HistoryScreen` Grouping:** Engine-aware stage labels, OSINT stages before fallback, full `PipelineSnapshot` JSON round-trip (branches, matches, stages), and collapsing legacy duplicate screenshot rows into a single History card.
- **`SafeLogger`:** API key / Bearer token redaction.

---

## 4. Known Platform Restrictions

1. **Android 9–10 Screen Capture:** Silent direct screenshots via `AccessibilityService.takeScreenshot()` require Android 11+. Older versions fall back to per-session MediaProjection consent.
2. **Search Engine Bot Checks:** Both Google Search and Brave Search may present interactive challenges or consent screens depending on IP reputation and WebView cookies; CrossProfile asks the user to verify directly.
3. **Client-Side API Keys:** API keys are encrypted at rest with Android Keystore AES-256-GCM and redacted from logs, but wide public distribution should proxy requests through a backend service.
4. **On-Device Model Downloads:** ONNX models are downloaded on demand from Hugging Face mirrors (`yolo11n` includes a `yolov8n` fallback mirror for HTTP 401/404 resilience).
