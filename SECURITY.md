# Security Policy

## Reporting a Vulnerability

Please do **not** open a public issue for security vulnerabilities.

Instead, report privately via **GitHub Security Advisories**:
- https://github.com/Shroud15/CrossProfile/security/advisories/new

Include reproduction steps, affected version/commit, and potential impact.

## Security Model & Guarantees

- **BYOK API Keys:** User-supplied Gemini and DeepSeek API keys are encrypted at rest with an Android Keystore **AES-256-GCM** master key (`SecureCredentialStore`), transmitted strictly via HTTP headers (`x-goog-api-key` / `Authorization: Bearer`), excluded from backups (`allowBackup="false"`, `data_extraction_rules.xml`), and redacted from logs (`SafeLogger`).
- **Accessibility Boundary:** `CrossProfileAccessibilityService` runs with `canRetrieveWindowContent="false"` so it cannot read window text.
- **Transport Security:** Cleartext HTTP traffic is disabled (`usesCleartextTraffic="false"`).
- **URL Validation & Tracking Cleanup:** Destination profile launches are strictly validated (`UsernameValidator`) to HTTPS and allowed domains across all 19 supported platform types (including safe public `OTHER` hosts), rejecting private/local hosts, reserved paths, and unsafe schemes (`javascript:`, etc.). Tracking query parameters (`fbclid`, `igsh`, `utm_*`, etc.) are stripped by `UrlSanitizer`.
- **Local Storage:** History records and saved screenshots live exclusively in private app storage and are deleted immediately when removed or cleared.

## Verifying Official Release APKs

Official releases published on GitHub Releases are signed with a dedicated 4,096-bit RSA key and strip Google Play's encrypted `DEPENDENCY_INFO_BLOCK`.

- **Signing Certificate SHA-256:**
  `18:F0:F7:15:48:87:CB:F6:F7:6A:62:F7:E2:EA:E8:13:77:64:5E:4C:C1:C6:06:57:95:8C:54:BE:F3:AB:59:66`

```bash
sha256sum -c SHA256SUMS.txt
apksigner verify --print-certs CrossProfile-v1.1.0-release.apk
```
