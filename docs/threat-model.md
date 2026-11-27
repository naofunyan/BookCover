# BooxCover Threat Model

This document captures the security threat model for BooxCover (`com.booxcover.app`) across all three distribution flavors (`github`, `play`, and `fdroid`).

---

## 1. Assets

| Asset | Description | Impact if Compromised |
|---|---|---|
| **Release Signing Key (`release.jks`)** | APK/AAB cryptographic identity for GitHub Releases and Google Play upload signing | Arbitrary malicious updates accepted by users' devices; total loss of supply-chain trust |
| **User Shared Storage (`MANAGE_EXTERNAL_STORAGE` / SAF)** | User books, documents, and personal files on internal storage and microSD (`github`/`fdroid`) | Unauthorized file disclosure, corruption, or deletion outside `Pictures/cover.png` |
| **Reading Privacy & Local Metadata** | Book titles, authors, file paths, and reading progress queried from Onyx NeoReader | Disclosure of private reading habits via logs, crash reports, backups, or network |
| **Device Availability & Battery** | E-Ink device memory (2–4 GB RAM) and battery life during background `:sync` monitoring | OOM crashes, CPU/battery drain, or parser hangs on crafted documents |
| **In-App Update Integrity (`github` only)** | Downloaded APK artifacts and `checksums-sha256.txt` served from GitHub Releases | Malicious APK installation or downgrade to a vulnerable version |

---

## 2. Entry Points

| # | Entry Point | Flavor Scope | Untrusted Input Source |
|---|---|---|---|
| E1 | **Document & Image Parsers** (`ZipArchiveReader`, `OpfXmlParser`, `EpubCoverExtractor`, `CbzCoverExtractor`, `MobiCoverExtractor`, `PdfCoverExtractor`, `BitmapDecodeUtils`) | All | User e-books (`.epub`, `.pdf`, `.cbz`, `.mobi`, `.azw3`) and user-picked custom wallpapers |
| E2 | **Direct Storage & SAF Resolvers** (`DirectFileStorageAccessor`, `SafStorageAccessor`, `ScreensaverWriter`) | `github`/`fdroid` (Direct), `play` (SAF) | File paths from NeoReader `Metadata`, `OpenDocument` / `OpenDocumentTree` URIs |
| E3 | **Onyx OS IPC & Providers** (`NeoReaderRepository`, `CoverSyncService`, `PlayLiveAutoSyncObserver`, `QuickSyncTileService`) | All | `ContentProvider` rows (`com.onyx.*`), Onyx broadcasts (`onyx.action.*`, `com.onyx.kreader.action.*`) |
| E4 | **Exported Android Components** (`MainActivity`, `QuickSyncTileService`, `BootCompletedReceiver`) | All | External `Intent` actions, flags, and extras from launcher, NaviBall, SystemUI, or third-party apps |
| E5 | **GitHub Releases API & Asset CDN** (`GithubUpdateChecker`, `GithubAppUpdateInstaller`) | `github` only | HTTPS JSON responses, 302 redirect `Location` headers, `checksums-sha256.txt`, downloaded APK files |
| E6 | **Opt-In Sentry Crash Reporting** (`CrashReporter`) | `github`, `play` | Unhandled exceptions, stack traces, and error messages potentially containing local paths or titles |

---

## 3. Trust Boundaries

```mermaid
flowchart LR
    subgraph Untrusted["Untrusted / External Inputs"]
        Books["E-Book & Image Files\n(Shared Storage / SD)"]
        Onyx["Onyx OS & NeoReader\n(ContentProviders / Broadcasts)"]
        ExtIntents["External App / OS Intents\n(Launcher / NaviBall / Boot)"]
        GitHub["GitHub Releases API\n& CDN Redirects"]
    end

    subgraph AppSandbox["BooxCover App Sandbox (Trusted Execution Boundary)"]
        Parsers["Hardened Parsers\n(Zip/XML/MOBI/PDF/Bitmap Bounds)"]
        Storage["Storage Guards\n(Canonical Root Allowlist / SAF)"]
        IPC["Intent & Extra Validators\n(Allowlists + Rate Limiters)"]
        Updater["In-App Updater Gate\n(HTTPS Allowlist + SHA-256 + Cert Pin)"]
        Scrubber["Sentry Privacy Scrubber\n(Opt-In + Path/Title Redaction)"]
    end

    subgraph Outputs["Protected Targets"]
        Cover["Pictures/cover.png\n(Atomic / MediaStore Write)"]
        Installer["Android PackageInstaller"]
        Sentry["Sentry Ingest\n(github/play opt-in only)"]
    end

    Books -->|"TB1: File I/O"| Parsers
    Books -->|"TB1: Path / URI"| Storage
    Onyx -->|"TB2: Cross-App IPC"| IPC
    ExtIntents -->|"TB2: Exported Components"| IPC
    GitHub -->|"TB3: TLS / HTTPS"| Updater

    Parsers --> Cover
    Storage --> Cover
    Updater -->|"TB4: Verified APK"| Installer
    AppSandbox -->|"TB5: Scrubbed Crash Events"| Sentry
```

---

## 4. STRIDE Analysis

| Entry Point | Threat (STRIDE) | Concrete Risk | Mitigation & Verification |
|---|---|---|---|
| **E1 Parsers** | **Tampering / DoS / Info Disclosure** | Zip-slip (`../`), zip bombs, XML XXE / Billion Laughs, crafted MOBI EXTH loops, oversized bitmaps causing OOM | `ZipArchiveReader` enforces `isSafeZipEntryName`, 25 MB entry / 40 MB cumulative / 10k entry / 100x ratio caps; `OpfXmlParser` disables `DOCDECL`/external entities & caps depth/events; `MobiCoverExtractor` enforces record/EXTH/time caps; `BitmapDecodeUtils` caps dimensions/pixels. Verified in `ParserSecurityTest.kt` & `ArchiveExtractionEndToEndTest.kt`. |
| **E2 Storage** | **Elevation / Tampering** | Path traversal reading `/data/data/...` or `/proc/...`, or writing outside `Pictures/cover.png` | `DirectFileStorageAccessor` canonicalizes paths and enforces external storage root regex/allowlist (logging sanitized rejections); `ScreensaverWriter` rejects traversal filenames. Verified in `DirectFileStorageAccessorSecurityTest.kt`. |
| **E3 Onyx IPC** | **Tampering / DoS** | SQL injection via NeoReader queries or broadcast floods triggering continuous re-renders | All `ContentResolver` queries use parameterized `selectionArgs` (`?`); `CoverSyncService` & `PlayLiveAutoSyncObserver` debounce and coalesce sleep broadcasts (`1500ms`). Verified in `NeoReaderRepositoryIntegrationTest.kt` & `DirectSyncServiceAndBootTest.kt`. |
| **E4 Exported Components** | **Spoofing / DoS / Elevation** | Spoofed intent extras (`SyncTrampolineActivity`), rapid sync spam, unguarded dev diagnostics in release | `FlavorComplianceTest.kt` locks exported components to `MainActivity`, `QuickSyncTileService`, and `BootCompletedReceiver`; `MainActivity`, `SyncTrampolineActivity`, `QuickSyncTileService`, and `BootCompletedReceiver` validate actions/extras and enforce `ExternalSyncRateLimiter`; `LegacyUiActivity` is stripped from `release` builds via `app/src/debug/`. |
| **E5 GitHub Updater** | **Spoofing / Tampering / Elevation** | HTTP MITM, open-redirect SSRF/phishing, unsigned/downgrade APK install, oversized download | Cleartext HTTP disabled globally (`network_security_config.xml`); `GithubUpdateChecker` enforces strict HTTPS `github.com/naofunyan/BooxCover` & GitHub CDN redirect allowlist; `GithubAppUpdateInstaller` enforces 50 MB cap, SHA-256 match against `checksums-sha256.txt`, package name + `longVersionCode` anti-downgrade + signing-cert SHA-256 match, immediate temp APK deletion, and sanitized `Log.w` on rejection. Verified in `GithubUpdateCheckerTest.kt` & `GithubAppUpdateInstallerTest.kt`. |
| **E6 Telemetry & Logs** | **Information Disclosure / Repudiation** | Leaking book titles, file paths, or `content://` URIs into Sentry or `logcat` | Sentry is opt-in (off by default), omitted completely from `fdroid`, separates `debug`/`release` DSNs & environments, disables PII/tracing/breadcrumbs, and scrubs paths/URIs/titles/UUIDs in `beforeSend`; R8 strips `Log.v`/`Log.d` in release. Verified in `CrashReporterTest.kt` & `FdroidCrashReporterTest.kt`. |
| **Supply Chain** | **Tampering** | Compromised GitHub Actions, unverified Gradle artifacts, leaked secrets, unsigned releases | Actions pinned by full commit SHA; `gradle/verification-metadata.xml` locks SHA-256 hashes; `release.yml` requires signing secrets (`exit 1` if missing), signs checksums with keyless Cosign, and generates SLSA provenance; CI runs Trivy SCA, Gitleaks, CodeQL (`github` + `play`), and `verifyShippedLicenses`. |

---

## 5. Explicit Design Decisions & Waivers

- **Force-Update Mechanism Waived:** BooxCover does not implement a mandatory force-update lockout gate. Because BooxCover is an offline-first local screensaver utility (and the `fdroid` flavor ships with zero `INTERNET` permission), locking users out of local functionality via remote kill-switches is inappropriate for the product model. Security updates are communicated via GitHub Security Advisories, release notes, and the non-blocking in-app update badge (`github` flavor).
