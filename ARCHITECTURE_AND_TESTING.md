# CrossProfile — Architecture & Testing Documentation

**Application Name:** `CrossProfile`  
**Application ID / Namespace / Package:** `com.shroud.crossprofile`  
**UI Framework:** Jetpack Compose + **Material 3 Expressive** (`androidx.compose.material3:material3:1.5.0-alpha12`, `MaterialExpressiveTheme`, `MotionScheme.expressive()`)  
**Min SDK / Target SDK / Compile SDK:** `28` / `36` / `36`

---

## 1. Core Identification Architecture

CrossProfile v1.1.0 runs an **OSINT-first** identification workflow that resolves official profiles across all major worldwide platforms via **Wikidata** and **native Kotlin username/link-in-bio pivots**, reserving embedded **Google Search** / **Brave Search** WebView scraping and global AI Call 2 strictly as a fallback:

1. **Unified Triggers**: Quick Settings Tile (`CrossProfileTileService`), Floating Bubble (`FloatingBubbleService`), and manual screenshot picker (`HomeScreen`) all invoke `IdentificationPipeline`.
2. **Automatic Platform Detection** (`SocialPlatformDetector`): Recognizes `com.facebook.katana`, `com.facebook.lite`, `com.instagram.android`, `com.instagram.lite`, and user-configured custom package overrides via `CrossProfileAccessibilityService` (`canRetrieveWindowContent="false"`) with `UsageStatsManager` fallback.
3. **Screen Capture**:
   - **Android 11+ (API 30+):** Popup-free direct capture via `AccessibilityService.takeScreenshot()` triggered from `DirectScreenshotTrigger`.
   - **Android 9–10 (API 28–29):** Transparent `CaptureConsentActivity` + `ScreenCaptureService` (`foregroundServiceType="mediaProjection"`) fallback via `VirtualDisplay` + `ImageReader`.
4. **Optional On-Device ONNX Screening** (`OnDeviceScreenshotScreener`): Runs when enabled on non-FB/IG screenshots (skipped on manual image picks):
   - **YuNet** face detector (`0.23 MB`, resident) — early exits with `PASS_FACE`.
   - **YOLO11n** person detector (with automatic **YOLOv8n** fallback mirror, resident) — early exits with `PASS_PERSON`.
   - **PP-OCRv3 Mobile** text line detector (`2.4 MB`, resident) + modular on-demand script recognizers, cleaned by `OnDeviceTextFilter`.
   - Quantized multilingual **NER** (`riidact/ner-multilingual` INT8 or `Xenova` DistilBERT NER fallback), loaded on demand, checked strictly for `PER` entities, and immediately closed to free RAM.
5. **AI Call 1** (`AIProvider.extractProfileFromImage` / `extractProfilesFromImage`): Sends the screenshot to the selected provider (`GeminiProvider` or `DeepSeekProvider`) to extract the profile name (or up to 6 distinct people/public figures in Multi-Detection mode).
6. **Primary Engine 1 — Wikidata Knowledge Graph** (`WikidataOsintClient`, CC0 1.0): Queries Wikidata (`wbsearchentities` + `wbgetentities`), filters disambiguation pages, and extracts official handles across 18 properties (`P2003`, `P2013`, `P11245`, `P2397`, `P7085`, `P2002`, `P11892`, `P2984`, `P6634`, `P4265`, `P5797`, `P3789`, `P12361`, `P2037`, `P3836`, `P1902`, `P345`, `P856`) plus English Wikipedia sitelinks.
7. **Primary Engine 2 — Native Kotlin Username Pivot & Link-in-Bio Crawler** (`UsernamePivotClient`): Bounded-concurrency checks across Bluesky, GitHub, Reddit, YouTube, TikTok, Telegram, Twitch, Pinterest, and automatic Linktree expansion (MIT Maigret/Sherlock patterns), plus `rel="me"`, JSON-LD `sameAs`, and outbound social link extraction from official websites.
8. **Strict Fallback Gate** (`GlobalOsintResolver.needsSearchFallback`): Google/Brave WebView scraping and AI Call 2 run **only** when Tool 1 + Tool 2 fail to find the opposite core platform (single FB⇄IG mode) or fewer than 2 distinct platforms (Multi-Detection / Any-Screen mode).
9. **Fallback Search Browser & Global AI Call 2** (`BraveSearchHostActivity` / `BraveParallelScraper` -> `AIProvider.identifyAllSocialProfiles`): Uses `SearchQueryBuilder.buildAllSocialsQuery()` and sends scraped results to Gemini (`systemInstruction`) or DeepSeek (`role: "system"`) using the unified global system prompt extracting up to 20 profiles across all platforms (including custom `OTHER` sites).
10. **Strict Validation, Tracking Cleanup, Launch & Dynamic Bubble**:
    - `UrlSanitizer` strips tracking parameters (`fbclid`, `igsh`, `utm_*`, etc.) while keeping essential IDs (`profile.php?id=`).
    - `UsernameValidator` enforces strict allowlists/regex rules across all 19 `SocialPlatform` types and blocks local/private/unsafe URLs.
    - Single FB/IG mode auto-opens the opposite app (with 1.5s `BackButtonGuard`) and parks `MultiResultsBubbleService` minimized when extra worldwide platforms are also found; Multi-Detection / Any-Screen mode opens the full dynamic bubble immediately.
10. **Local Room History (v2)** (`CrossProfileDatabase` + `HistoryRepository`):
    - Stores metadata plus legible compressed local screenshots (`<= 1080px` in `filesDir/history_thumbs/`, decoded asynchronously with power-of-2 downsampling via `ImageUtils.decodeSampledBitmap`).
    - Supports live search, reference-safe single delete (`countByThumbnailPath`), clear-all, full-screen **Search Details** dialog, and a zoomable full-screen screenshot viewer (opened only by tapping the preview inside an opened detail card).

---

## 2. AI Provider Matrix

| Provider | Endpoint | Default Model | Vision Support | Notes |
| --- | --- | --- | --- | --- |
| Google Gemini | `https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent` | `gemini-3.5-flash-lite` | Yes | Key sent in `x-goog-api-key` header. Filters `"thought": true` parts. Supports live model discovery and same-provider failover. |
| DeepSeek | `https://api.deepseek.com/chat/completions` | `deepseek-flash` | Yes (`deepseek-flash`, `deepseek-v4-flash-vision-exp`) | Inline base64 `image_url`, cancellable OkHttp calls, `max_tokens = 2048`. Text-only models (`deepseek-v4-pro`, `deepseek-chat`) are explicitly rejected. |

Both providers share a single configured `OkHttpClient` from `AIProviderManager` (`connectTimeout=12s`, `readTimeout=22s`, `writeTimeout=22s`, `callTimeout=26s`).

---

## 3. Unit Test Coverage (`CrossProfileUnitTest.kt`)

All **33 JVM unit tests** run via `./gradlew :app:testDebugUnitTest`:

- **`UsernameValidator`:** Valid Instagram & Facebook handles, numeric `profile.php?id=` / `/people/` URLs, reserved paths, unsafe schemes, cross-domain rejection.
- **`SearchQueryBuilder`:** Query generation and real `search.brave.com` / `www.google.com` URLs (confirming no commercial search API endpoints).
- **`BravePageClassifier`:** Brave & Google CAPTCHA/consent detection, `/url?q=` unwrapping, `/goto?url=` detection, SearchGuard stub detection, and social handle synthesis (rejecting generic words and multi-word display names without `@handle`).
- **`BraveHtmlScraper`:** Brave snippets, modern Google `/goto?url=` organic cards & citation pills, escaped hydration script decoding, slider CAPTCHA payload detection, and non-false-positive handling when inline scripts reference `recaptcha`/`/sorry/index`.
- **`ExtractionCompletenessEvaluator`:** Screenshot fallback triggers and highest-level selection.
- **`JsonExtractionParser`:** Fence stripping, Stage 1 single & multi-detection deduplication, Stage 2 uncertain handling, candidate ordering, and Google Search supplemental candidate attribution.
- **`GeminiProvider` / `ModelCatalog`:** Thought-part filtering and honest DeepSeek vision capability flags.
- **`OnDeviceTextFilter`:** UI noise stripping and multilingual name preservation.
- **`PipelineStage`:** Engine-aware labels and details for Google Search vs Brave Search.
- **`SafeLogger`:** API key / Bearer token redaction.

---

## 4. Known Platform Restrictions

1. **Android 9–10 Screen Capture:** Silent direct screenshots via `AccessibilityService.takeScreenshot()` require Android 11+. Older versions fall back to per-session MediaProjection consent.
2. **Search Engine Bot Checks:** Both Google Search and Brave Search may present interactive challenges or consent screens depending on IP reputation and WebView cookies; CrossProfile asks the user to verify directly.
3. **Client-Side API Keys:** API keys are encrypted at rest with Android Keystore AES-256-GCM and redacted from logs, but wide public distribution should proxy requests through a backend service.
4. **On-Device Model Downloads:** ONNX models are downloaded on demand from Hugging Face mirrors (`yolo11n` includes a `yolov8n` fallback mirror for HTTP 401/404 resilience).
