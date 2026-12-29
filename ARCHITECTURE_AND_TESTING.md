# CrossProfile — Architecture & Testing Documentation

**Application Name:** `CrossProfile`  
**Application ID / Namespace / Package:** `com.shroud.crossprofile`  
**UI Framework:** Jetpack Compose + **Material 3 Expressive** (`androidx.compose.material3:material3:1.5.0-alpha12`, `MaterialExpressiveTheme`, `MotionScheme.expressive()`)  
**Min SDK / Target SDK / Compile SDK:** `28` / `36` / `36`

---

## 1. Core Identification Architecture

CrossProfile runs a two-stage AI workflow bridged by an embedded web search browser (**Google Search** or **Brave Search**):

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
6. **Embedded Search Browser (Google Search or Brave Search)**:
   - **Foreground mode:** Sequentially opens the real search website inside visible `BraveSearchHostActivity` (updated dynamically via `activeRequestState` and `onNewIntent`).
   - **Background mode:** Runs `BraveParallelScraper` with engine-aware concurrency and timeouts (Google: `2` tabs, `300ms` stagger, `24s` query timeout, `20s` readiness budget; Brave: `3` tabs, `150ms` stagger, `18s` query timeout, `15s` readiness budget).
   - **No commercial Search APIs are used.**
7. **Multi-Level Scraping & Fallback Hierarchy**:
   - **Level 1**: Raw/hydrated HTML snapshot parsed with Jsoup (`BraveHtmlScraper`), including Google `/url?q=` unwrapping, modern Google `/goto?url=CAES...` card & citation pill synthesis, and JSON/URL-escaped script URL decoding.
   - **Level 2**: Rendered DOM extraction via injected JavaScript (`BraveDomScripts`), using visible `innerText` and counting `/goto?url=` links, `#rso` headings, and SearchGuard loading state.
   - **Level 3**: Full visible rendered page text extraction.
   - **Level 4–5**: Viewport / multi-scroll screenshot fallback when DOM/HTML extraction is incomplete (narrowed on Google to avoid needless fallbacks when social matches are already present).
   - **Level 6**: Honest verification detection (`BravePageClassifier`). Google's SearchGuard JS bootstrap stub (`<title>Google Search</title>` with near-empty visible text) is treated as `StillLoading` instead of a CAPTCHA. Real challenges/consent walls (`/sorry/`, `consent.google.`, `/captcha/slider`, visible Turnstile/hCaptcha/reCAPTCHA widgets) open the interactive WebView for direct user completion and are **never** bypassed.
8. **AI Call 2** (`AIProvider.identifyDestinationUsername`): Sends collected results (and any fallback screenshots) to the **exact same provider and model instance** resolved at the start of the run, with engine-aware prompt hints and supplemental candidate merging via `JsonExtractionParser.mergeWithSupplementalCandidates()`.
9. **Strict Validation, Launch & Floating Results**:
   - `UsernameValidator` checks handle format, reserved paths, HTTPS scheme, allowed hostnames, and numeric FB `profile.php?id=` patterns.
   - Single-profile FB/IG runs launch the native app via `ProfileLauncher` (with browser fallback and 1.5s `BackButtonGuard`).
   - Multi-Detection runs or non-FB/IG triggers display `MultiResultsBubbleService` (dark-mode aware, edge-snapping squircle bubble listing both FB and IG matches with notification Dismiss action).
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

All **27 JVM unit tests** run via `./gradlew :app:testDebugUnitTest`:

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
