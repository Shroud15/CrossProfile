<p align="center">
  <img src="docs/banner.png" alt="CrossProfile — Jump Facebook to Instagram in 1 tap or find unlimited people in waves of 6 across 18+ platforms on Android with a live branching pipeline" width="100%" />
</p>

<h1 align="center">CrossProfile — Facebook ⇄ Instagram &amp; Any-Screen People Finder</h1>

<p align="center">
  <strong>Stop switching apps and scrolling past lookalikes. Jump between Facebook and Instagram in one tap — or find unlimited people and celebrities on <em>any</em> screen, across 18+ platforms, in a ranked floating bubble.</strong>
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
  <a href="https://shroud15.github.io/CrossProfile/"><strong>Website</strong></a> ·
  <a href="https://github.com/Shroud15/CrossProfile/releases/latest"><strong>Download APK</strong></a> ·
  <a href="#how-it-works-under-the-hood"><strong>How It Works</strong></a> ·
  <a href="ARCHITECTURE_AND_TESTING.md"><strong>Architecture</strong></a> ·
  <a href="SECURITY.md"><strong>Security</strong></a> ·
  <a href="CHANGELOG.md"><strong>Changelog</strong></a>
</p>

---

## What CrossProfile Does

### 1. One-Tap Facebook ⇄ Instagram Switching
Viewing someone on **Facebook** and want their **Instagram** — or vice versa? With Multi-Detection turned off, tap the **Floating Bubble** or top **Quick Settings Tile**:
- On **Facebook** → automatically finds and opens their matching **Instagram** profile.
- On **Instagram** → automatically finds and opens their matching **Facebook** profile.

Works across `Facebook`, `FB Lite`, `Instagram`, `IG Lite`, and custom package names. If extra accounts on other platforms are also found, they stay parked in a minimized bubble on the screen edge.

### 2. Find People & Celebrities on *Any* Screen (18+ Platforms)
Watching a video, reading an article, browsing YouTube, X, Reddit, Chrome, or looking at a photo gallery? You **do not** need Facebook or Instagram open. Tap from *any* screen to identify who is on screen — even without their names written in text — and pop up matching public links across **18+ platforms worldwide**:

> **Instagram · Facebook · YouTube · TikTok · X (Twitter) · Threads · Snapchat · LinkedIn · Reddit · Twitch · Telegram · Bluesky · GitHub · Pinterest · Spotify · IMDb · Wikipedia · Official Websites** *(plus other public profile pages)*

Matches appear right over your screen in a **floating results bubble**, ordered from **highest-confidence best match down to lower-confidence alternatives** so you can tap any account directly.

### 3. Unlimited Multi-Detection & Live Branching Pipeline
Turn on **Multi-Detection** whenever a post, video, comment thread, or group photo shows more than one person. CrossProfile handles **unlimited people in concurrent waves of 6**, and lets you watch every person travel through a **live animated branching pipeline** — splitting from one starting stream into labeled per-person paths, taking direct lookup or fallback routes independently, and converging back into one ranked list.

### 4. One-Card History Replay & Pinch-Zoom Viewer
Every screenshot creates **one single History card** (never cluttered with duplicate cards per profile). Tap any card to reopen the **exact full Pipeline screen** for that run — complete with the branching diagram, every discovered username grouped by person, diagnostics, step timeline, and a **tappable screenshot preview** with pinch-to-zoom (`1x–5x`) and double-tap zoom. You can also pick any saved screenshot right from Home.

---

## Why People Switch to CrossProfile

- **Zero trackers & no root:** Free and open source under MIT. Runs on standard Android 9.0–16+ devices with no developer server or subscription.
- **Bring Your Own Key (BYOK):** Use your own **Google Gemini** or **DeepSeek** API key — encrypted on-device and never shared with a third-party backend.
- **Saves your time and API usage:** Optional on-device screening skips empty or non-person screenshots before calling cloud AI, with live byte-weighted download progress bars and locked toggles until required packs are downloaded.
- **Verified, clean FOSS APK:** Dedicated 4,096-bit RSA signing, published `SHA256SUMS.txt`, stripped Google Play metadata, and Obtainium auto-updates.

---

## Download & Verify (`v1.1.0`)

| Option | Link | Notes |
| --- | --- | --- |
| **Release APK (recommended)** | [GitHub Releases (`latest`)](https://github.com/Shroud15/CrossProfile/releases/latest) | Signed with permanent 4,096-bit RSA key (`CrossProfile-v1.1.0-release.apk`) |
| **Debug APK** | [GitHub Releases (`latest`)](https://github.com/Shroud15/CrossProfile/releases/latest) | Debuggable build for testing/logs (`CrossProfile-v1.1.0-debug.apk`) |
| **Obtainium Auto-Updates** | [Add to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/Shroud15/CrossProfile) | Tracks tagged GitHub Releases automatically |
| **Project Website** | [shroud15.github.io/CrossProfile](https://shroud15.github.io/CrossProfile/) | Features, privacy overview, verification & FAQ |

### First-Run Setup

1. Open **Providers**, pick **Google Gemini** (default) or **DeepSeek**, enter your API key, and tap **Test vision**.
2. Enable **Accessibility** (*Settings → Accessibility → CrossProfile*) for popup-free screenshots on Android 11+, automatic FB/IG detection, and the 1.5s accidental Back-button guard.
3. Turn on the **Floating Bubble** or add the **Quick Settings Tile** from Home — then tap it from Facebook, Instagram, or **any** app.
4. *(Optional)* Open **On-Device Models** to download modular screening packs and enable token-saving screening toggles, and pick your preferred fallback search engine and foreground/background mode in **Settings**.

### Cryptographic Verification

Every tagged release publishes `SHA256SUMS.txt` and strips Google Play's encrypted `DEPENDENCY_INFO_BLOCK` (`dependenciesInfo.includeInApk = false`).

- **Official Release Signing Certificate SHA-256:**
  `18:F0:F7:15:48:87:CB:F6:F7:6A:62:F7:E2:EA:E8:13:77:64:5E:4C:C1:C6:06:57:95:8C:54:BE:F3:AB:59:66`

```bash
sha256sum -c SHA256SUMS.txt
apksigner verify --print-certs CrossProfile-v1.1.0-release.apk
```

---

## How It Works Under the Hood

No Termux, Python, or root required — runs natively on Android 9.0–16+.

CrossProfile uses an **OSINT-first** architecture that queries verified public knowledge graphs and username/link-in-bio pivots first, and **strictly bypasses** web search scraping whenever verified social handles are found.

```mermaid
flowchart TD
    A["Trigger Anywhere (Bubble / Tile / Picker)"] --> B["AI Call 1 — Identify People / Celebrities"]
    B --> C["Branch (N) — Concurrent Waves of 6"]
    C --> D["Person #i Branch"]
    D --> E["OSINT Lane (Primary · Zero CAPTCHAs)"]
    E --> E1["Wikidata CC0 1.0 (18 Properties + Wikipedia)"]
    E --> E2["Kotlin Username Pivot & Link-in-Bio (rel='me', sameAs, Linktree)"]
    E1 --> F{"Verified Social Hit?"}
    E2 --> F
    F -- Yes (Bypass Search!) --> I["Merge All Waves"]
    F -- No (Strict Fallback Only) --> G["Google / Brave WebView Global Search"]
    G --> H["AI Call 2 — Global Stage-2 System Prompt"]
    H --> I
    I --> J["UrlSanitizer & UsernameValidator"]
    J --> K["Native App Open / Ranked Floating Bubble"]
    K --> L["Room v3 — 1 Card per Screenshot + Full Pipeline Replay"]
```

Both AI calls in any run always use the **exact same provider and model**.

### Technical Highlights

- **Primary Engine 1 — Wikidata Knowledge Graph (CC0 1.0):** Queries Wikidata's public API first (zero API key, zero CAPTCHAs) across 18 official properties: `P2003` (Instagram), `P2013` (Facebook), `P11245`/`P2397` (YouTube), `P7085` (TikTok), `P2002` (X), `P11892` (Threads), `P2984` (Snapchat), `P6634` (LinkedIn), `P4265` (Reddit), `P5797` (Twitch), `P3789` (Telegram), `P12361` (Bluesky), `P2037` (GitHub), `P3836` (Pinterest), `P1902` (Spotify), `P345` (IMDb), `P856` (official website), plus English Wikipedia sitelinks.
- **Primary Engine 2 — Native Kotlin Username Pivot & Link-in-Bio Crawler:** Uses curated MIT Maigret/Sherlock endpoint patterns (Bluesky, GitHub, Reddit, YouTube, TikTok, Telegram, Twitch, Pinterest, plus Linktree expansion) and crawls official websites for IndieWeb `rel="me"`, JSON-LD `sameAs`, and outbound social links.
- **Strict Fallback — Embedded Google Search & Brave Search WebView + Global AI Call 2:** Runs **only** when Wikidata and native pivots do not return sufficient verified social handles (`GlobalOsintResolver.needsSearchFallback`, excluding bare Wikipedia/Website entries). Parses DOM/HTML/JS hydration payloads and modern Google `/goto?url=` cards, then feeds results into unified global Stage-2 system prompts (`systemInstruction` on Gemini, `role: "system"` on DeepSeek) extracting up to 20 verified profiles (including custom `OTHER` sites). Never bypasses CAPTCHAs.
- **Unlimited Multi-Detection Waves & `PipelineFlowDiagram`:** Removed the earlier 6-person cap in `JsonExtractionParser` (DeepSeek `max_tokens = 4096`). Runs `chunked(6)` concurrent waves with live per-person `PersonBranchState` tracking, liquid/particle flow animations, OSINT-miss backtrack animation, and a unified merge node.
- **One-Card History Persistence (Room v3, `MIGRATION_2_3`):** Saves a serialized `PipelineSnapshot` JSON column on a single row per screenshot run (legacy duplicates collapse automatically in UI) and restores the exact `PipelineDetailContent` screen with grouped usernames and `1x–5x` pinch-zoom screenshot viewer.
- **Tracking-Parameter Cleanup (`UrlSanitizer`):** Strips `fbclid`, `igsh`, `igshid`, `mibextid`, `si`, `utm_*`, and related trackers while preserving essential IDs (`profile.php?id=`).
- **Independent BYOK AI Vision Providers:**
  - **Google Gemini** (`gemini-3.5-flash-lite` default): Live model discovery (`GET /v1beta/models`), `x-goog-api-key` header auth, thought-part filtering, and same-provider failover.
  - **DeepSeek** (`deepseek-flash`): Inline base64 `image_url` vision (`max_tokens = 4096`). Text-only models (`deepseek-v4-pro`, `deepseek-chat`) are explicitly rejected.
- **Modular On-Device ONNX Screening:** Optional on-demand downloads into `filesDir/onnx_models/` — **YuNet** face (`0.23 MB`), **YOLO11n** person (with **YOLOv8n** mirror fallback), **PP-OCRv3** mobile detector (`2.4 MB`) + per-script recognizers, and quantized multilingual **NER** (`riidact/ner-multilingual` INT8 or `Xenova` DistilBERT NER). Features byte-weighted multi-artifact progress bars, cancel support, and locked/dimmed toggles until required packs are downloaded.
- **Material 3 Expressive UI Polish:** Jetpack Compose, `MaterialExpressiveTheme`, `MotionScheme.expressive()`, dynamic color, Light/Dark/System themes, clean bottom-nav **Home** reset, header-clean **Providers** screen, non-truncating status pills, and live `ON_RESUME` permission refresh (Usage Access, Accessibility, Overlay).

### Tech Stack

| Layer | Technologies |
| --- | --- |
| Language & Build | Kotlin `2.0.21`, AGP `8.11.0`, Gradle `8.14.3`, KSP `2.0.21-1.0.28`, Java `17` |
| UI | Jetpack Compose (`compose-bom:2025.05.00`), Material 3 Expressive (`1.5.0-alpha12`), Navigation Compose `2.8.9` |
| Persistence | Room `2.6.1` (schema **v3**, `MIGRATION_1_2`, `MIGRATION_2_3`), DataStore Preferences `1.1.1` |
| Networking & Parsing | OkHttp `4.12.0`, Kotlinx Serialization `1.7.3`, Kotlinx Coroutines `1.9.0`, Jsoup `1.18.3` |
| On-Device ML | ONNX Runtime Android `1.21.0` |
| Security | Android Keystore (`AES-256-GCM`), `allowBackup="false"`, `usesCleartextTraffic="false"` |
| Testing & CI | JUnit `4.13.2` (**39/39 tests**), Coroutines Test `1.9.0`, GitHub Actions CI + GitHub Pages |

---

## Permissions & Privacy

| Permission / Capability | Purpose |
| --- | --- |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Calls your chosen AI provider, queries public Wikidata/pivot endpoints, loads fallback WebView results when needed, and downloads optional ONNX packs. |
| `AccessibilityService` (`canRetrieveWindowContent="false"`) | Reads **only** foreground package names for FB/IG detection, performs direct screenshots on Android 11+, and runs the 1.5s Back guard. Never reads window text. |
| `SYSTEM_ALERT_WINDOW` | Optional draggable Floating Bubble trigger and Floating Results bubble. |
| `FOREGROUND_SERVICE` (`mediaProjection` / `specialUse`) | Android 9–10 screen capture fallback and user-enabled floating overlays. |
| `POST_NOTIFICATIONS` | Pipeline progress, Cancel action, and verification/error alerts. |
| `PACKAGE_USAGE_STATS` | Optional foreground app detection fallback when Accessibility is off. |

No API keys, credentials, or personal data are bundled in this repository. Keys entered in-app are encrypted at rest with Android Keystore `AES-256-GCM`, sent strictly in HTTP headers, redacted by `SafeLogger`, and excluded from backups. CrossProfile discovers public profiles only — it cannot access private accounts and never bypasses CAPTCHAs.

---

## Build from Source

Prerequisites: **JDK 17** and **Android SDK 36** (`platform-tools`, `platforms;android-36`, `build-tools;36.0.0`).

```bash
git clone https://github.com/Shroud15/CrossProfile.git
cd CrossProfile

# Run all 39 JVM unit tests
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

## Documentation, Disclaimer & License

- [Architecture & Testing](ARCHITECTURE_AND_TESTING.md) · [Changelog](CHANGELOG.md) · [Contributing](CONTRIBUTING.md) · [Security Policy](SECURITY.md) · [Third-Party Notices](THIRD_PARTY_NOTICES.md)
- **Disclaimer:** CrossProfile is an independent open-source utility and is not affiliated with, endorsed by, or sponsored by Meta (Facebook/Instagram), Google, ByteDance (TikTok), X Corp, Brave Software, or DeepSeek. Use responsibly and in accordance with applicable laws and platform terms.
- Licensed under the [MIT License](LICENSE).
