<p align="center">
  <img src="docs/banner.png" alt="CrossProfile — Open-Source No-Root Android App to Find Matching Facebook and Instagram Profiles with BYOK AI Vision, Google Search &amp; Brave Search WebView" width="100%" />
</p>

<h1 align="center">CrossProfile</h1>

<p align="center">
  <strong>Open-source, no-root Android app (APK) to find someone's matching Facebook ⇄ Instagram profile in one tap — powered by BYOK AI vision and live Google Search / Brave Search WebView scraping.</strong>
</p>

<p align="center">
  <a href="https://shroud15.github.io/CrossProfile/">
    <img src="https://img.shields.io/badge/Website-Live%20Landing%20Page-5B3CE6?style=for-the-badge&logo=githubpages&logoColor=white" alt="CrossProfile Live Website" />
  </a>
  <a href="https://github.com/Shroud15/CrossProfile/releases/latest">
    <img src="https://img.shields.io/github/v/release/Shroud15/CrossProfile?style=for-the-badge&color=006A6A&label=Download%20APK" alt="Latest Release APK" />
  </a>
  <br />
  <a href="https://github.com/Shroud15/CrossProfile/releases">
    <img src="https://img.shields.io/github/downloads/Shroud15/CrossProfile/total?color=38BDF8&label=Downloads" alt="Total APK Downloads" />
  </a>
  <a href="https://github.com/Shroud15/CrossProfile/actions/workflows/android-ci.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/Shroud15/CrossProfile/android-ci.yml?branch=main&label=Android%20CI" alt="Android CI Build" />
  </a>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/Shroud15/CrossProfile">
    <img src="https://img.shields.io/badge/Obtainium-Auto--Update-8B5CF6?logo=android&logoColor=white" alt="Add CrossProfile to Obtainium" />
  </a>
  <img src="https://img.shields.io/badge/Android-9.0%E2%80%9316%2B%20(No%20Root)-3DDC84?logo=android&logoColor=white" alt="Android 9.0 to 16+ No Root" />
  <img src="https://img.shields.io/badge/Privacy-Zero%20Trackers%20%C2%B7%20BYOK-006A6A" alt="Zero Trackers BYOK" />
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-MIT-blue.svg" alt="MIT License" />
  </a>
</p>

<p align="center">
  <a href="https://shroud15.github.io/CrossProfile/"><strong>Project Website</strong></a> ·
  <a href="https://github.com/Shroud15/CrossProfile/releases/latest"><strong>Releases &amp; APK</strong></a> ·
  <a href="ARCHITECTURE_AND_TESTING.md"><strong>Architecture</strong></a> ·
  <a href="SECURITY.md"><strong>Security</strong></a> ·
  <a href="CHANGELOG.md"><strong>Changelog</strong></a>
</p>

---

**CrossProfile** is a free, open-source, **no-root Android app** for **reverse social profile lookup** and **bidirectional Facebook ⇄ Instagram discovery**. From a single Quick Settings tile tap, floating bubble tap, or saved screenshot, CrossProfile extracts the profile name using your own **Google Gemini** or **DeepSeek** vision API key (BYOK), searches the live **Google Search** or **Brave Search** website inside an embedded WebView (zero commercial search APIs), identifies the best matching account(s), validates the handle/URL safely, and launches the native app directly.

> **Disclaimer:** CrossProfile is an independent open-source utility. It is not affiliated with, endorsed by, or sponsored by Meta (Facebook/Instagram), Google, Brave Software, or DeepSeek. Use responsibly and in accordance with applicable laws and platform terms.

---

## Why CrossProfile?

Finding someone's corresponding **Instagram profile from Facebook** (or **Facebook page from Instagram**) on a phone usually means copying the name, switching apps, typing search queries manually, filtering out fan accounts, and jumping back and forth. CrossProfile streamlines that workflow in one tap while keeping your API keys and history strictly on your device:

- **One-tap triggers:** Works via Android **Quick Settings Tile**, customizable **Floating Bubble** overlay, or the manual screenshot picker on Home.
- **No paid search APIs:** Embeds the real **Google Search** and **Brave Search** websites inside WebView with foreground and background scraping modes.
- **Bring Your Own Key (BYOK):** Zero intermediary backend, zero subscriptions, zero trackers. Your Gemini or DeepSeek key is encrypted in Android Keystore (`AES-256-GCM`).
- **Multi-Detection & Dual-Platform Results:** Handles screenshots containing up to 6 people or recognizable public figures and displays matching **Facebook and Instagram** links in a floating squircle bubble.

---

## How It Works

```mermaid
flowchart LR
    A["Trigger<br/>(Tile / Bubble / Picker)"] --> B["Platform Detection<br/>(Accessibility / UsageStats)"]
    B --> C{"Non-FB/IG &<br/>Screening On?"}
    C -- Yes --> D["On-Device ONNX<br/>(YuNet → YOLO11n → OCR → NER)"]
    D -- Skip --> X["Stop & Save Tokens"]
    D -- Pass --> E["AI Call 1<br/>Extract Name(s)"]
    C -- No --> E
    E --> F["Embedded WebView<br/>Google Search or Brave Search"]
    F --> G["Multi-Level Scraper<br/>(DOM / HTML / Text / Screenshot)"]
    G --> H["AI Call 2<br/>(Same Provider & Model)"]
    H --> I["Validate URL & Handle"]
    I --> J["Open Native App /<br/>Multi-Results Bubble"]
    J --> K["Local Room History<br/>& Screenshot Viewer"]
```

Both AI calls in a single run always use the **exact same provider and model** resolved at the start of the workflow.

---

## Key Features

- **Bidirectional Facebook ⇄ Instagram Discovery:** Works seamlessly with `Facebook`, `FB Lite`, `Instagram`, `IG Lite`, and custom package overrides.
- **Embedded Google Search & Brave Search WebView:**
  - Supports **Foreground** (visible in-app browser) and **Background** (parallel headless WebView scraper) modes.
  - Parses modern Google Search encrypted `/goto?url=` cards and AI Overview citation pills, treats Google's SearchGuard bootstrap stub as loading instead of a CAPTCHA, and cascades through DOM, HTML (`Jsoup`), visible text, and viewport screenshot fallbacks.
  - **Honest verification handling:** If Google Search or Brave Search requests human verification or consent, CrossProfile surfaces the interactive WebView for you to complete directly — it never attempts to bypass CAPTCHAs.
- **Independent BYOK AI Vision Providers:**
  - **Google Gemini** (`gemini-3.5-flash-lite` default) with live model discovery (`GET /v1beta/models`), `x-goog-api-key` header auth, thought-part filtering, and same-provider failover.
  - **DeepSeek** (`deepseek-flash`) with inline base64 `image_url` vision support. Text-only models (e.g. `deepseek-v4-pro`) are explicitly rejected rather than simulated.
- **Multi-Detection & Messenger-Style Results Bubble:** Detects up to 6 distinct people in a single capture and displays both Instagram and Facebook matches in a dark-mode-aware, edge-snapping floating squircle bubble with a notification Dismiss action.
- **Direct Capture & Back-Button Guard:** Uses Android 11+ `AccessibilityService.takeScreenshot()` for popup-free capture (falling back to MediaProjection consent on Android 9–10) and guards accidental Back presses for 1.5s after opening a profile.
- **Local History & Full-Screen Zoomable Screenshot Viewer:** Stores searchable history and legible compressed local screenshots (≤ 1080px) in Room v2. Tap any card to open full-screen **Search Details**, then tap the screenshot preview inside the opened card for a **pinch-to-zoom (`1x–5x`) / double-tap zoom** viewer. Reference-safe deletion cleans up orphaned files automatically.
- **Optional On-Device ONNX Screening:** Modular models downloaded on demand into `filesDir/onnx_models/`: **YuNet** face (`0.23 MB`) → **YOLO11n** person (with **YOLOv8n** mirror fallback) → **PP-OCRv3** mobile detector (`2.4 MB`) + per-script recognizers → quantized multilingual **NER** (`riidact/ner-multilingual` INT8 or `Xenova` DistilBERT NER).
- **Material 3 Expressive UI:** Built with Jetpack Compose, `MaterialExpressiveTheme`, `MotionScheme.expressive()`, dynamic color, wavy progress indicators, and Light/Dark/System themes.

---

## Download & Verify (`v1.0.0`)

| Option | Link | Notes |
| --- | --- | --- |
| **Production Release APK** | [GitHub Releases (`latest`)](https://github.com/Shroud15/CrossProfile/releases/latest) | Signed with dedicated 4,096-bit RSA key (`CrossProfile-v1.0.0-release.apk`) |
| **Debug APK** | [GitHub Releases (`latest`)](https://github.com/Shroud15/CrossProfile/releases/latest) | Debuggable build attached alongside release (`CrossProfile-v1.0.0-debug.apk`) |
| **Obtainium Auto-Updates** | [Add to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/Shroud15/CrossProfile) | Tracks GitHub Releases automatically |
| **Landing Page** | [shroud15.github.io/CrossProfile](https://shroud15.github.io/CrossProfile/) | Features, FAQ, privacy summary & downloads |

### Cryptographic Verification

Every tagged release publishes `SHA256SUMS.txt` and strips Google Play's encrypted `DEPENDENCY_INFO_BLOCK` (`dependenciesInfo.includeInApk = false`) for clean FOSS verification.

- **Official Release Signing Certificate SHA-256:**
  `18:F0:F7:15:48:87:CB:F6:F7:6A:62:F7:E2:EA:E8:13:77:64:5E:4C:C1:C6:06:57:95:8C:54:BE:F3:AB:59:66`

```bash
sha256sum -c SHA256SUMS.txt
apksigner verify --print-certs CrossProfile-v1.0.0-release.apk
```

---

## Tech Stack

| Layer | Technologies |
| --- | --- |
| Language & Build | Kotlin `2.0.21`, AGP `8.11.0`, Gradle `8.14.3`, KSP `2.0.21-1.0.28`, Java `17` |
| UI | Jetpack Compose (`compose-bom:2025.05.00`), Material 3 Expressive (`1.5.0-alpha12`), Navigation Compose `2.8.9` |
| Persistence | Room `2.6.1` (schemas in `app/schemas/`), DataStore Preferences `1.1.1` |
| Networking & Parsing | OkHttp `4.12.0`, Kotlinx Serialization `1.7.3`, Kotlinx Coroutines `1.9.0`, Jsoup `1.18.3` |
| On-Device ML | ONNX Runtime Android `1.21.0` |
| Security | Android Keystore (`AES-256-GCM`), `allowBackup="false"`, `usesCleartextTraffic="false"` |
| Testing & CI | JUnit `4.13.2` (27 tests), Coroutines Test `1.9.0`, GitHub Actions CI + GitHub Pages |

---

## Permissions & Privacy

| Permission / Capability | Purpose |
| --- | --- |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Calls your chosen AI provider, loads Google/Brave Search in WebView, and downloads optional ONNX models. |
| `AccessibilityService` (`canRetrieveWindowContent="false"`) | Reads **only** foreground package names for FB/IG detection, performs direct screenshots on Android 11+, and runs the 1.5s Back guard. Never reads screen text. |
| `SYSTEM_ALERT_WINDOW` | Optional draggable Floating Bubble trigger and Multi-Results floating bubble. |
| `FOREGROUND_SERVICE` (`mediaProjection` / `specialUse`) | Android 9–10 screen capture fallback and user-enabled floating bubble overlays. |
| `POST_NOTIFICATIONS` | Pipeline step progress, Cancel button, and verification/error alerts. |
| `PACKAGE_USAGE_STATS` | Optional foreground app detection fallback when Accessibility is off. |

No API keys, personal data, or credentials are bundled in this repository. Keys entered in-app are encrypted at rest with Android Keystore AES-256-GCM, sent strictly in HTTP headers, redacted by `SafeLogger`, and excluded from backups.

---

## Project Structure

```text
CrossProfile/
├── .github/
│   ├── ISSUE_TEMPLATE/                # Bug report & feature request templates
│   ├── PULL_REQUEST_TEMPLATE.md
│   └── workflows/
│       ├── android-ci.yml             # Tests, builds debug/release APKs, signs & publishes releases
│       └── pages.yml                  # Deploys GitHub Pages landing site
├── app/
│   ├── schemas/                       # Exported Room database schemas (v1, v2)
│   └── src/
│       ├── main/java/com/shroud/crossprofile/
│       │   ├── ai/                    # GeminiProvider, DeepSeekProvider, JsonExtractionParser, ModelCatalog
│       │   ├── browser/               # BraveSearchHostActivity, BraveParallelScraper, BraveHtmlScraper, BraveDomScripts, BravePageClassifier
│       │   ├── capture/               # CaptureConsentActivity, ScreenCaptureService (Android 9–10 fallback)
│       │   ├── core/                  # Models, AppPreferences, SecureCredentialStore, ImageUtils, SafeLogger, SearchQueryBuilder, UsernameValidator
│       │   ├── data/                  # Room DB (v2), IdentificationDao, IdentificationEntity, HistoryRepository
│       │   ├── pipeline/              # IdentificationPipeline, PipelineController, notifications
│       │   ├── platform/              # CrossProfileAccessibilityService, SocialPlatformDetector, ProfileLauncher, BackButtonGuard
│       │   ├── screening/             # OnDeviceModelCatalog, OnDeviceModelManager, OnDeviceScreenshotScreener, OnDeviceTextFilter
│       │   ├── trigger/               # CrossProfileTileService, FloatingBubbleService, MultiResultsBubbleService, DirectScreenshotTrigger
│       │   └── ui/                    # Compose screens, Material 3 Expressive components, theme, navigation
│       └── test/java/com/shroud/crossprofile/
│           └── CrossProfileUnitTest.kt # 27 JVM unit tests
├── docs/                              # Hero banner, social preview PNG/SVG
├── fastlane/metadata/android/en-US/   # Store/F-Droid/IzzyOnDroid descriptions, icon, feature graphic, changelogs
├── site/                              # GitHub Pages landing site (index.html, robots.txt, sitemap.xml)
├── ARCHITECTURE_AND_TESTING.md
├── CHANGELOG.md
├── CONTRIBUTING.md
├── SECURITY.md
├── THIRD_PARTY_NOTICES.md
└── LICENSE
```

---

## Build from Source

Prerequisites: **JDK 17** and **Android SDK 36** (`platform-tools`, `platforms;android-36`, `build-tools;36.0.0`).

```bash
git clone https://github.com/Shroud15/CrossProfile.git
cd CrossProfile

# Run all 27 JVM unit tests
./gradlew :app:testDebugUnitTest

# Build debug & release APKs (release falls back to debug signing when no keystore is configured)
./gradlew :app:assembleDebug :app:assembleRelease
```

### First-Run Setup on Device

1. Open **AI Providers**, choose **Google Gemini** or **DeepSeek**, enter your API key, and tap **Test vision**.
2. Enable **Accessibility** (Settings → Accessibility → CrossProfile) for popup-free screenshots, automatic FB/IG detection, and the 1.5s Back-button guard.
3. Optionally enable the **Floating Bubble** or tap **Add Tile** on Home to add CrossProfile to Quick Settings.
4. Select **Google Search** or **Brave Search** (and Foreground or Background mode) in **Settings**.

---

## Documentation & License

- [Architecture & Testing](ARCHITECTURE_AND_TESTING.md)
- [Changelog](CHANGELOG.md)
- [Contributing](CONTRIBUTING.md)
- [Security Policy](SECURITY.md)
- [Third-Party Notices](THIRD_PARTY_NOTICES.md)
- Licensed under the [MIT License](LICENSE).
