# Contributing to CrossProfile

Thanks for helping improve **CrossProfile**!

## Development Setup

- **JDK 17**
- **Android SDK 36** (`platform-tools`, `platforms;android-36`, `build-tools;36.0.0`)
- Standard Android Studio or CLI Gradle

```bash
git clone https://github.com/Shroud15/CrossProfile.git
cd CrossProfile
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

## Core Principles (Please Follow in PRs)

1. **No CAPTCHA / Bot-Check Bypassing:** CrossProfile only detects verification/consent pages and surfaces the interactive WebView for the user to complete directly. Do not add automated solvers or anti-bot bypasses.
2. **No Commercial Search APIs:** Web search stays inside the embedded WebView using real Google Search or Brave Search pages.
3. **Same Provider Per Run:** Both AI stages of a single run must use the provider/model selected by the user — never silently switch providers mid-run or simulate vision on text-only models.
4. **Privacy First:** Never commit API keys, keystores, personal information, or tracking SDKs. Keep `canRetrieveWindowContent="false"` on `CrossProfileAccessibilityService` and route logs through `SafeLogger`.
5. **Tests Required:** Add or update unit tests in `app/src/test/java/com/shroud/crossprofile/CrossProfileUnitTest.kt` for parser, classifier, validator, or model-catalog changes.

## Pull Request Workflow

1. Fork the repository and create a topic branch (`git checkout -b fix/my-change`).
2. Keep changes focused and ensure `./gradlew :app:testDebugUnitTest :app:assembleDebug` passes.
3. Open a pull request against `main` describing what changed, why, and how you tested it.
