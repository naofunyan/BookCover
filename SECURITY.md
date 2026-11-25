# Security Policy

## Scope & Threat Model

BooxCover ships in three flavors:
- **`github`** (direct storage access via `MANAGE_EXTERNAL_STORAGE`, background foreground service, optional manual GitHub update check, opt-in Sentry crash reporting)
- **`fdroid`** (direct storage access via `MANAGE_EXTERNAL_STORAGE`, background foreground service, 100% offline with no `INTERNET` permission)
- **`play`** (Storage Access Framework + `MediaStore`, `JobScheduler`, opt-in Sentry crash reporting)

Because the `github` and `fdroid` builds hold broad external storage access and parse untrusted e-book files (`EPUB`, `CBZ`, `MOBI`, `AZW3`, `PDF`) automatically in the background, we treat the following as high-priority security issues:
- Parser vulnerabilities (zip bombs, path traversal / zip-slip, XXE, native decoder crashes, denial-of-service / battery drain from crafted files)
- Unauthorized file reads or writes outside intended book storage / `Pictures/cover.png`
- Abuse of exported Android components (`MainActivity`, `BootCompletedReceiver`, `QuickSyncTileService`)
- Supply-chain, release-pipeline, signing, or update-check spoofing issues
- Unintended leakage of book titles, file paths, or user identifiers in logs or crash reports

## Supported Versions

Only the latest release on `main` receives security updates.

| Version | Supported |
|---|---|
| Latest (`1.x`) | Yes |
| Older releases | No (please upgrade to the latest release) |

## Reporting a Vulnerability

Please **do not** report security vulnerabilities through public GitHub Issues.

Instead, report them privately using **GitHub Security Advisories**:
- https://github.com/naofunyan/BooxCover/security/advisories/new

If you cannot use GitHub Security Advisories, email the maintainer directly at **naofunyan@gmail.com** with the subject `[SECURITY] BooxCover: <short summary>`.

Please include:
- Affected version and flavor (`github`, `play`, or `fdroid`)
- Steps to reproduce (and a minimal proof-of-concept file or `adb` command if applicable)
- Expected impact

We aim to acknowledge reports within **72 hours** and provide a status update or remediation plan within **7 days**.

## Signing Key Compromise

If the release signing key is ever suspected of compromise:
1. A security advisory will be published immediately on GitHub Security Advisories and the repository README.
2. Compromised release artifacts will be flagged, and the signing key will be rotated following [`docs/key-rotation.md`](docs/key-rotation.md).
3. Users can verify every official release APK using the published signing certificate SHA-256 fingerprint, `checksums-sha256.txt` (Sigstore Cosign bundle), and GitHub SLSA build provenance attestations (`gh attestation verify`).
