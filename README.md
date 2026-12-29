<p align="center">
  <img src="docs/banner.png" alt="CrossProfile — Jump between Facebook and Instagram in one tap, or identify people and celebrities from any screen on Android" width="100%" />
</p>

<h1 align="center">CrossProfile — Facebook ⇄ Instagram &amp; Worldwide Profile Finder</h1>

<p align="center">
  <strong>Jump between Facebook and Instagram in one tap — or spot up to 6 people and celebrities on <em>any</em> app, video, or photo and pop up their matching Instagram, Facebook, YouTube, TikTok, X, Threads, LinkedIn &amp; worldwide profiles in a floating bubble.</strong>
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

**CrossProfile** is a free, open-source, **no-root Android app** that connects people across **Facebook** and **Instagram** — and works on **any screen across your entire phone** to identify who is on screen. Tap the floating bubble or Quick Settings tile anywhere, and CrossProfile finds the person (or celebrity) and pops up their matching **Facebook & Instagram profiles** without forcing you to switch apps and search manually.

> **Disclaimer:** CrossProfile is an independent open-source utility. It is not affiliated with, endorsed by, or sponsored by Meta (Facebook/Instagram), Google, Brave Software, or DeepSeek. Use responsibly and in accordance with applicable laws and platform terms.

---

## What CrossProfile Does

### 1. Automatic Facebook ⇄ Instagram Switching (Single-Profile Mode)
Viewing someone on **Facebook** and want their **Instagram** — or vice versa? With Multi-Detection turned **off**, just tap the **floating bubble** or **Quick Settings tile**:
- On **Facebook** → automatically finds and opens their matching **Instagram** profile.
- On **Instagram** → automatically finds and opens their matching **Facebook** profile.

Works across `Facebook`, `FB Lite`, `Instagram`, `IG Lite`, and custom package names.

### 2. Identify People & Celebrities on *Any* Screen (All Major Platforms Worldwide)
Watching a video, reading an article, browsing YouTube, X, Reddit, Chrome, or looking at any photo on your phone? You **do not** need Facebook or Instagram open. Just tap the **floating bubble** or **Quick Settings tile** at the top on *any* screen:
- CrossProfile recognizes **who the people or celebrities are** on that screen (even when their names aren't written in text, up to 6 distinct people at once).
- It looks up their official usernames across **Instagram, Facebook, YouTube, TikTok, X (Twitter), Threads, Snapchat, LinkedIn, Reddit, Twitch, Telegram, Bluesky, GitHub, Pinterest, Spotify, IMDb, Wikipedia, official websites, and other platforms worldwide**.
- At the end, it displays every match right over your screen in a **floating results bubble**, **ranked from highest-confidence best match down to lower-confidence alternative profiles** so you can tap any account directly.

### 3. Multi-Detection Mode (Up to 6 People at Once)
Turn on **Multi-Detection** in Settings whenever a screen, post, comment section, video, or photo features more than one person. CrossProfile extracts up to **6 distinct people and celebrities** at once — even inside Facebook or Instagram — discovers their handles across platforms worldwide, and lists every match in the **floating results bubble** ordered from highest confidence down to lower-confidence alternatives.

### 4. Pick a Saved Screenshot Anytime
You can also choose any photo or screenshot straight from the Home screen to run the exact same lookup — and review past searches later in **History** with full-screen details and a pinch/double-tap zoomable screenshot viewer.

---

## Why Use CrossProfile?

- **One-tap triggers everywhere:** Floating Bubble overlay, Android Quick Settings Tile, or Home screenshot picker.
- **No subscriptions or trackers:** Free and open source under MIT, zero analytics, zero intermediary developer server.
- **Bring Your Own Key (BYOK):** Plug in your own Google Gemini or DeepSeek API key — encrypted on your device with Android Keystore (`AES-256-GCM`).
- **Saves your time (and tokens):** Optional on-device screening skips empty/non-person screenshots before calling cloud AI.

---

## Download & Verify (`v1.1.0`)

| Option | Link | Notes |
| --- | --- | --- |
| **Production Release APK** | [GitHub Releases (`latest`)](https://github.com/Shroud15/CrossProfile/releases/latest) | Signed with dedicated 4,096-bit RSA key (`CrossProfile-v1.1.0-release.apk`) |
| **Debug APK** | [GitHub Releases (`latest`)](https://github.com/Shroud15/CrossProfile/releases/latest) | Debuggable build attached alongside release (`CrossProfile-v1.1.0-debug.apk`) |
| **Obtainium Auto-Updates** | [Add to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/Shroud15/CrossProfile) | Tracks GitHub Releases automatically |
| **Landing Page** | [shroud15.github.io/CrossProfile](https://shroud15.github.io/CrossProfile/) | Features, FAQ, privacy summary & downloads |

### First-Run Setup on Device

1. Open **AI Providers**, choose **Google Gemini** or **DeepSeek**, enter your API key, and tap **Test vision**.
2. Enable **Accessibility** (Settings → Accessibility → CrossProfile) for popup-free screenshots on Android 11+, automatic FB/IG detection, and the 1.5s Back-button guard.
3. Enable the **Floating Bubble** or tap **Add Tile** on Home to add CrossProfile to Quick Settings — then tap it from Facebook, Instagram, or **any** app on your phone.
4. Pick your preferred search engine and foreground/background mode in **Settings**.

### Cryptographic Verification

Every tagged release publishes `SHA256SUMS.txt` and strips Google Play's encrypted `DEPENDENCY_INFO_BLOCK` (`dependenciesInfo.includeInApk = false`) for clean FOSS verification.

- **Official Release Signing Certificate SHA-256:**
  `18:F0:F7:15:48:87:CB:F6:F7:6A:62:F7:E2:EA:E8:13:77:64:5E:4C:C1:C6:06:57:95:8C:54:BE:F3:AB:59:66`

```bash
sha256sum -c SHA256SUMS.txt
apksigner verify --print-certs CrossProfile-v1.1.0-release.apk
```

---

## How It Works Under the Hood (OSINT-First + Fallback Search)

```mermaid
flowchart LR
    A["Trigger Anywhere<br/>(Tile / Bubble / Picker)"] --> B["Screen Context<br/>(FB / IG / Any App)"]
    B --> C{"Non-FB/IG &<br/>Screening On?"}
    C -- Yes --> D["On-Device ONNX<br/>(YuNet → YOLO11n → OCR → NER)"]
    D -- Skip --> X["Stop & Save Tokens"]
    D -- Pass --> E["AI Call 1<br/>Identify Name(s) / Celebrities"]
    C -- No --> E
    E --> O1["Tool 1: Wikidata Graph<br/>(CC0 Official Social IDs)"]
    E --> O2["Tool 2: Username Pivot &<br/>Link-in-Bio / rel='me' Crawler"]
    O1 --> G{"Enough Verified<br/>Handles?"}
    O2 --> G
    G -- Yes --> I["Validate URL & Clean Trackers"]
    G -- No (Fallback Only) --> F["Google / Brave WebView<br/>Global Multi-Platform Search"]
    F --> H["AI Call 2 (Global System Prompt)<br/>Same Provider & Model"]
    H --> I
    I --> J["Auto-Open Native App /<br/>Worldwide Results Bubble"]
    J --> K["Local Room History<br/>& Screenshot Viewer"]
```

Google Search / Brave Search scraping and AI Call 2 are **strictly reserved as a fallback** when Wikidata and native username/link-in-bio pivots do not yield sufficient verified handles. Both AI calls in a single run always use the **exact same provider and model**.

---

## Technical Details & Features

- **Primary Engine 1 — Wikidata Knowledge Graph (CC0 1.0):** Queries Wikidata's public API first (~200 ms, zero API key, zero CAPTCHAs) across `P2003` (Instagram), `P2013` (Facebook), `P11245`/`P2397` (YouTube), `P7085` (TikTok), `P2002` (X), `P11892` (Threads), `P2984` (Snapchat), `P6634` (LinkedIn), `P4265` (Reddit), `P5797` (Twitch), `P3789` (Telegram), `P12361` (Bluesky), `P2037` (GitHub), `P3836` (Pinterest), `P1902` (Spotify), `P345` (IMDb), `P856` (official website), and English Wikipedia sitelinks.
- **Primary Engine 2 — Native Kotlin Username Pivot & Link-in-Bio Crawler:** Uses curated MIT Maigret/Sherlock endpoint patterns (Bluesky, GitHub, Reddit, YouTube, TikTok, Telegram, Twitch, Pinterest, plus automatic Linktree expansion) and crawls official websites for IndieWeb `rel="me"`, JSON-LD `sameAs`, and outbound social anchors.
- **Fallback Engine — Embedded Google Search & Brave Search WebView + Global System Prompt:** Runs **only** when Wikidata and pivots fall short. Searches across all social platforms worldwide, parses DOM/HTML/JS hydration payloads + modern Google `/goto?url=` cards, and feeds scraped results into a unified global Stage-2 system prompt (`systemInstruction` on Gemini, `role: "system"` on DeepSeek) extracting up to 20 verified accounts across every platform (including custom `OTHER` sites). Never bypasses CAPTCHAs.
- **Tracking-Parameter Cleanup (`UrlSanitizer`):** Strips `fbclid`, `igsh`, `igshid`, `mibextid`, `si`, `utm_*`, and related tracking params while preserving essential IDs (`profile.php?id=`).
- **Independent BYOK AI Vision Providers:**
  - **Google Gemini** (`gemini-3.5-flash-lite` default) with live model discovery (`GET /v1beta/models`), `x-goog-api-key` header auth, thought-part filtering, and same-provider failover.
  - **DeepSeek** (`deepseek-flash`) with inline base64 `image_url` vision support. Text-only models (e.g. `deepseek-v4-pro`) are explicitly rejected rather than simulated.
- **Multi-Detection & Messenger-Style Results Bubble:** Detects up to 6 distinct people or celebrities in a single capture and shows both Instagram and Facebook handles in a dark-mode-aware, edge-snapping squircle bubble — **ranked from highest-confidence best match down to lower-confidence alternative profiles** — with a notification Dismiss action.
- **Popup-Free Capture & Back-Button Guard:** Uses Android 11+ `AccessibilityService.takeScreenshot()` (with MediaProjection fallback on Android 9–10) and protects against accidental Back presses for 1.5s after opening a profile.
- **Local History & Full-Screen Screenshot Viewer:** Stores searchable history and legible compressed local screenshots (≤ 1080px) in Room v2. Tap any card for full-screen **Search Details**, then tap the preview inside the opened card for a **pinch-to-zoom (`1x–5x`) / double-tap zoom** viewer. Reference-safe deletion removes orphaned files automatically.
- **Optional On-Device ONNX Screening:** Modular downloads into `filesDir/onnx_models/`: **YuNet** face (`0.23 MB`) → **YOLO11n** person (with **YOLOv8n** mirror fallback) → **PP-OCRv3** mobile detector (`2.4 MB`) + per-script recognizers → quantized multilingual **NER** (`riidact/ner-multilingual` INT8 or `Xenova` DistilBERT NER).
- **Material 3 Expressive UI:** Built with Jetpack Compose, `MaterialExpressiveTheme`, `MotionScheme.expressive()`, dynamic color, wavy progress indicators, and Light/Dark/System themes.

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
| Testing & CI | JUnit `4.13.2` (33 tests), Coroutines Test `1.9.0`, GitHub Actions CI + GitHub Pages |

---

## Permissions & Privacy

| Permission / Capability | Purpose |
| --- | --- |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Calls your chosen AI provider, loads search results in WebView, and downloads optional ONNX models. |
| `AccessibilityService` (`canRetrieveWindowContent="false"`) | Reads **only** foreground package names for FB/IG detection, performs direct screenshots on Android 11+, and runs the 1.5s Back guard. Never reads screen text. |
| `SYSTEM_ALERT_WINDOW` | Optional draggable Floating Bubble trigger and Floating Results bubble. |
| `FOREGROUND_SERVICE` (`mediaProjection` / `specialUse`) | Android 9–10 screen capture fallback and user-enabled floating bubble overlays. |
| `POST_NOTIFICATIONS` | Pipeline step progress, Cancel button, and verification/error alerts. |
| `PACKAGE_USAGE_STATS` | Optional foreground app detection fallback when Accessibility is off. |

No API keys, personal data, or credentials are bundled in this repository. Keys entered in-app are encrypted at rest with Android Keystore AES-256-GCM, sent strictly in HTTP headers, redacted by `SafeLogger`, and excluded from backups.

---

## Build from Source

Prerequisites: **JDK 17** and **Android SDK 36** (`platform-tools`, `platforms;android-36`, `build-tools;36.0.0`).

```bash
git clone https://github.com/Shroud15/CrossProfile.git
cd CrossProfile

# Run all 33 JVM unit tests
./gradlew :app:testDebugUnitTest

# Build debug & release APKs (release falls back to debug signing when no keystore is configured)
./gradlew :app:assembleDebug :app:assembleRelease
```

---

## Open-Source Credits & Data Sources

- **Wikidata Knowledge Graph** — CC0 1.0 Public Domain
- **Maigret** (`soxoj/maigret`) & **Sherlock** (`sherlock-project/sherlock`) username lookup rule patterns — MIT License
- **ClearURLs** tracking parameter cleanup pattern — LGPL-3.0 reference concept
- **OpenCV Zoo YuNet** (MIT), **PaddleOCR PP-OCRv3** (Apache 2.0), **ONNX Runtime** (MIT), **OkHttp** (Apache 2.0), **Jsoup** (MIT)

## Documentation & License

- [Architecture & Testing](ARCHITECTURE_AND_TESTING.md)
- [Changelog](CHANGELOG.md)
- [Contributing](CONTRIBUTING.md)
- [Security Policy](SECURITY.md)
- [Third-Party Notices](THIRD_PARTY_NOTICES.md)
- Licensed under the [MIT License](LICENSE).
