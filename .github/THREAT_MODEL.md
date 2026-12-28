# BookCover Threat Model

**Scope:** Android application (`com.naofunyan.bookcover`) across all three distribution flavors (`github`, `play`, `fdroid`).  
**Last Updated:** 2026-12-27

---

## 1. System Overview & Distribution Matrix

BookCover runs locally on Onyx Boox Android E-Ink devices to detect the currently active book, extract its cover, render an E-Ink-optimized screensaver (`Pictures/cover.png` or `Pictures/Screensaver/cover.png`), and notify Onyx's standby/dream subsystem.

| Capability / Surface | `github` | `play` | `fdroid` |
|---|---|---|---|
| **Storage Access** | `MANAGE_EXTERNAL_STORAGE` / legacy RW (`DirectFileStorageAccessor`) | SAF + `MediaStore` (`SafStorageAccessor`) | `MANAGE_EXTERNAL_STORAGE` / legacy RW (`DirectFileStorageAccessor`) |
| **Background Sync** | `CoverSyncService` (`:sync` FGS) | `ContentTriggerSyncJobService` + in-process `PlayLiveAutoSyncObserver` | `CoverSyncService` (`:sync` FGS) |
| **Network (`INTERNET`)** | Yes (GitHub Releases + opt-in Sentry) | Yes (opt-in Sentry only) | **No** (100% offline; zero network permission) |
| **In-App Updater** | Yes (`REQUEST_INSTALL_PACKAGES`, `GithubAppUpdateInstaller`) | No (`NoOpAppUpdateInstaller`) | No (`NoOpAppUpdateInstaller`) |
| **Usage Access (`PACKAGE_USAGE_STATS`)** | Optional (off by default, reader tie-breaker) | **Omitted** | Optional (off by default, reader tie-breaker) |
| **Crash Reporting** | Opt-in Sentry (`CrashReporter`, off by default) | Opt-in Sentry (`CrashReporter`, off by default) | **Omitted** (stubbed, zero Sentry SDK) |

All manifest permission and exported-component invariants per flavor are continuously enforced in unit tests by `FlavorComplianceTest`.

---

## 2. Assets to Protect

1. **User Reading Privacy Data:** Local ebook library paths, filenames, book titles, authors, and reading progress (`NeoReader`, `KOReader`, `Librera`, `Readest` `last-book-cover.png`, plus local sidecar covers and Calibre `metadata.opf`). Must never leave the device (other than explicitly scrubbed stack traces if the user enables Sentry, or user-edited support drafts).
2. **App-Private Storage:** `SharedPreferences` (`SyncPreferences`), including Privacy Mode and exclusion rules (hidden book titles/paths, ignored folders, ignored formats), optional user-entered lockscreen Contact Info overlay text (`ownerInfoText`, capped at 60 chars), persisted SAF URI grants, cached cover previews, custom fallback wallpaper, and temporary APK update downloads. Must remain protected from cloud backup, device transfer, and path traversal.
3. **Shared-Storage Outputs:** Generated `Pictures/cover.png` / `Pictures/Screensaver/cover.png` (including optional Contact Info overlay when configured), and (when KOReader is enabled on `github`/`fdroid`) `koreader/patches/2-bookcover-live-progress.lua`. Writes must stay confined to intended filenames/directories.
4. **Device Availability & Battery:** Background `PARTIAL_WAKE_LOCK` (`CoverSyncService`) and CPU/disk parsing budgets must not be exhausted by malformed ebooks or spoofed local broadcasts.
5. **Release & Supply-Chain Integrity:** Signing keystore (`KEYSTORE_BASE64`), CI secrets (`SENTRY_DSN`), dependency graph (`gradle/verification-metadata.xml`, `app/gradle.lockfile`), and published APK/AAB binaries.

---

## 3. Architecture, Entry Points & Trust Boundaries

```mermaid
flowchart LR
    subgraph LocalUntrusted["Untrusted Local Files & Sidecars"]
        Books["Ebook Files (EPUB/PDF/CBZ/MOBI/Image)"]
        Sidecars["Reader Sidecars (KOReader Lua / Librera JSON / Readest PNG / Sidecar Covers & OPF)"]
    end

    subgraph DeviceIPC["Device Apps & Android OS"]
        Onyx["Onyx NeoReader ContentProvider & System Intents"]
        ThirdPartyApps["Arbitrary Local Apps (Intent / Broadcast Senders)"]
    end

    subgraph AppSandbox["BookCover Sandbox (com.naofunyan.bookcover)"]
        Parsers["Bounded Parsers (ZipArchiveReader, LuaTableMiniParser, Bitmaps)"]
        StorageGuard["Storage Boundaries (DirectFileStorageAccessor, SafStorageAccessor)"]
        IpcGuard["Exported Components & Rate Limiters (AutoSyncBroadcastRateLimiter)"]
        Updater["GitHub Updater (github only: Allowlist, SHA-256, Cert Pin)"]
        Scrubber["Sentry Scrubber (CrashReporter) & R8 Log Stripping"]
    end

    subgraph SharedOut["Shared Storage Outputs"]
        CoverOut["Pictures/cover.png & Screensaver Dir"]
        KoPatch["koreader/patches/2-bookcover-live-progress.lua"]
    end

    subgraph External["External Services (Omitted in fdroid)"]
        GitHub["GitHub Releases API & Assets (HTTPS)"]
        Sentry["Sentry Crash Ingestion (Opt-In HTTPS)"]
    end

    Books --> StorageGuard --> Parsers --> CoverOut
    Sidecars --> StorageGuard --> Parsers
    StorageGuard --> KoPatch
    Onyx --> IpcGuard
    ThirdPartyApps -. "Spoofed Broadcasts / Intents" .-> IpcGuard
    IpcGuard --> Parsers
    GitHub <-- "TLS + Verification" --> Updater
    Scrubber -- "Scrubbed Stack Traces Only" --> Sentry
```

### Concrete Entry Points
- **Document & Sidecar Inputs:** `ZipArchiveReader`, `EpubCoverExtractor`, `CbzCoverExtractor`, `MobiCoverExtractor`, `PdfCoverExtractor`, `DirectImageCoverExtractor`, `SidecarCoverResolver` (sidecar covers & Calibre `metadata.opf`), `KoReaderSource` (`LuaTableMiniParser`), `LibreraSource`, `ReadestSource` (`last-book-cover.png`).
- **Onyx & OS IPC Inputs:** `NeoReaderRepository` (`ContentResolver` queries), `UsageStatsManager` (optional tie-breaker on `github`/`fdroid`), manifest-exported `MainActivity`, `QuickSyncTileService`, `PrivacyModeTileService` (`BIND_QUICK_SETTINGS_TILE`), `BootCompletedReceiver`, and dynamically registered `RECEIVER_EXPORTED` receivers in `CoverSyncService` (`github`/`fdroid`), `PlayLiveAutoSyncObserver` (`play`), and `ForegroundReaderTracker` (`ACTION_ONYX_TOP_COMPONENT_CHANGE`).
- **Network Inputs (`github` / `play` only):** GitHub Releases JSON/checksums/APK downloads (`GithubUpdateChecker`, `GithubAppUpdateInstaller`), and Sentry SDK transport (`CrashReporter`).

---

## 4. STRIDE Threat Matrix

| Category | Threat Scenario | Mitigations in Code / Config | Automated Guardrails |
|---|---|---|---|
| **Spoofing** | Malicious local app spoofs Onyx/NeoReader custom broadcasts (`ACTION_BEFORE_GOING_TO_SLEEP`, `ACTION_DOCUMENT_SAVED`, `ACTION_ONYX_TOP_COMPONENT_CHANGE`, etc.) on `RECEIVER_EXPORTED` dynamic receivers or floods exported launcher/tile/boot receivers | `AutoSyncBroadcastRateLimiter` in `AutoSyncRuntime.kt` wired into `CoverSyncService` & `PlayLiveAutoSyncObserver` (`5000ms` before-sleep, `2000ms` sleep-save, `1000ms` book events, `500ms` app switch) while leaving OS-protected `ACTION_SCREEN_OFF` unthrottled; `ForegroundReaderTracker` restricts `ACTION_ONYX_TOP_COMPONENT_CHANGE` to `ReaderSourceRegistry.KNOWN_READER_PACKAGES`; `PrivacyModeTileService` requires `BIND_QUICK_SETTINGS_TILE` with `ExternalSyncRateLimiter(1_000L)` and fail-closed rollback; `ExternalSyncRateLimiter` on `BootCompletedReceiver` (`10s`), `QuickSyncTileService` (`2s`), `SyncTrampolineActivity` (`2s`), and `MainActivity` NaviBall (`2s`) | `AutoSyncRuntimeTest`, `DirectSyncServiceAndBootTest`, `PlaySyncJobAndObserverTest`, `LaunchersAndReceiversTest`, `PrivacyModeTileServiceTest`, `ForegroundReaderTrackerTest` |
| **Spoofing** | Network MITM or redirect hijacks GitHub in-app update (`github` flavor) | `network_security_config.xml` sets `cleartextTrafficPermitted="false"`; `GithubAppUpdateInstaller` & `GithubUpdateChecker` enforce HTTPS GitHub host/redirect allowlists (`MAX_REDIRECTS = 3`) + SHA-256 verification (`checksums-sha256.txt`) + signing certificate pin | `FlavorComplianceTest`, `GithubUpdateCheckerTest`, `GithubAppUpdateInstallerTest` |
| **Tampering** | Malicious EPUB/CBZ entry name, sidecar filename, or custom folder path triggers zip-slip / directory traversal / symlink escape | `isSafeZipEntryName` rejects blank names, NUL bytes, leading `/` or `\`, drive letters, and `..` segments; `SidecarCoverResolver` rejects blank/`.`, `..`, `/`, `\`, NUL names via `isSafeChildName` + `isPathCoveredByGrant` + hardened `OpfXmlParser` (no DTD/XXE, `2 MB` cap); `DirectFileStorageAccessor.isCanonicalPathAllowed`, `LibreraSource.watchedDirectories`, and `ReadestSource` canonicalize/validate granted roots and reject symlinks or paths outside storage roots; `CoverSyncService` passes all `watchedDirectories`/`activeBookWatchedDirectories` through `resolveAllowedReadableDir`; `KoReaderPatchManager` validates canonical prefix for patches/temp files; `ScreensaverWriter` enforces safe filenames + atomic writes | `ParserSecurityTest`, `DirectFileStorageAccessorSecurityTest`, `LibreraSourceTest`, `SidecarCoverResolverTest`, `ReadestSourceTest`, `KoReaderPatchManagerTest`, `ScreensaverWriterTest` |
| **Tampering** | Compromised dependency, unsigned artifact, or build tampering | Gradle artifact checksum verification (`gradle/verification-metadata.xml`), locked dependency graph (`app/gradle.lockfile`), Trivy SCA + Gitleaks + CodeQL + Android Lint + `verifyShippedLicenses` in CI, `dependenciesInfo` disabled for reproducible builds, keyless Cosign signature (`checksums-sha256.txt.sigstore.json`), SLSA build provenance | `ci.yml`, `release.yml`, `verifyShippedLicenses` |
| **Repudiation** | Dispute over whether a published APK/AAB is genuine or built from tagged source | Signed release APKs/AABs, published `signing-cert-sha256.txt`, SHA-256 checksums signed with keyless Cosign, and SLSA provenance linked to tagged commit in public GitHub Releases | `release.yml` (`attest-build-provenance`, `cosign sign-blob`) |
| **Information Disclosure** | User book titles, reading history, local file paths, SAF URIs, Privacy exclusions, or Contact Info text leak via Sentry, Logcat, Android backups, standby covers, or storage reads | `android:allowBackup="false"`, `backup_rules.xml`, and `data_extraction_rules.xml` exclude all domains; Privacy Mode & exclusion rules (`PrivacyExclusions`) hide sensitive covers on standby; `ownerInfoText` is sanitized (`sanitizeOwnerInfoText`, single-line, capped at 60 chars) and never logged or sent to Sentry; Sentry is strictly opt-in with `options.dataCollection` off, tracing/breadcrumbs disabled, and `CrashReporter.scrubPrivacyData` regex redaction (`fdroid` omits Sentry & `INTERNET`); `proguard-rules.pro` strips `Log.v`/`Log.d`/`Log.i` in R8 release builds and `Log.w`/`Log.e` avoid path/title/URI interpolation; `DirectFileStorageAccessor` blocks `/data`, `/proc`, `/etc`, `/sys` | `FlavorComplianceTest` (manifest, backup, NSC, R8 log stripping, static `Log.w/e` guardrail), `PrivacyExclusionMatcherTest`, `StandbyOverlaysRendererTest`, `CrashReporterTest`, `FdroidCrashReporterTest` |
| **Denial of Service** | Crafty archive (ZIP bomb), oversized Lua/JSON/OPF/Readest cover, unbounded folder scan, huge cover image, or rapid WakeLock broadcast causes OOM/battery drain | `ZipArchiveReader` enforces `MAX_ZIP_ENTRY_BYTES = 25 MB`, `MAX_ZIP_TOTAL_BYTES_READ = 40 MB`, `MAX_ZIP_ENTRIES = 10,000`, `MAX_ZIP_COMPRESSION_RATIO = 100`; `OpfXmlParser` enforces `MAX_XML_DOCUMENT_BYTES = 2 MB`, depth `64`, events `100,000`; `LuaTableMiniParser` enforces `MAX_INPUT_CHARS = 512 KB`, `MAX_DEPTH = 16`; `LibreraSource` enforces `MAX_JSON_BYTES = 512 KB`; `ReadestSource` enforces `MAX_COVER_BYTES = 25 MB`, `inJustDecodeBounds` validation, bounded SHA-256 reads, and TTL-throttled discovery scans; `DirectFileStorageAccessor` bounds BFS (`MAX_DIRECT_SCAN_DIRS = 160`, depth `<= 2`) and `SafStorageAccessor` bounds scans (`MAX_SAF_SCAN_DIRS = 24`, `MAX_SAF_LEAF_PROBES = 64`, `350 ms` budget); `EinkImageOptimizer` processes 64-row strips to avoid full-frame copies; `BitmapDecodeUtils` subsamples bitmaps cleanly; `CoverSyncService` enforces `AutoSyncBroadcastRateLimiter` + 10s `PARTIAL_WAKE_LOCK` safety timeout | `ParserSecurityTest`, `ReadestSourceTest`, `EinkImageOptimizerTest`, `SafStorageAccessorIntegrationTest`, `BitmapDecodeUtilsTest`, `DirectSyncServiceAndBootTest` |
| **Elevation of Privilege** | Over-privileged manifest components or malicious APK downgrade/re-sign via in-app updater | Strict per-flavor permission allowlists and explicit `android:exported` checks (`PrivacyModeTileService` strictly allowlisted alongside `MainActivity` and `QuickSyncTileService`; `play` omits `MANAGE_EXTERNAL_STORAGE`, `FOREGROUND_SERVICE*`, `PACKAGE_USAGE_STATS`, `REQUEST_INSTALL_PACKAGES`; `fdroid` omits `INTERNET`, `REQUEST_INSTALL_PACKAGES`); `CoverSyncService` isolated in `:sync` process; `GithubAppUpdateInstaller` enforces package name match, signing cert match, size bounds, and monotonic `versionCode` anti-downgrade | `FlavorComplianceTest`, `GithubAppUpdateInstallerTest` |

---

## 5. Non-Goals / Out-of-Scope Assumptions

- **Rooted Devices & Physical Access:** BookCover assumes Android's app sandbox and hardware/OS lockscreen remain intact; once a third-party app already holds `MANAGE_EXTERNAL_STORAGE` or root privileges on the device, it can already read shared ebook files directly without going through BookCover.
- **Third-Party Reader Vulnerabilities:** Security of NeoReader, KOReader, Librera, and Onyx system receivers themselves is outside BookCover's codebase.
- **Unmodified System APIs on Boox Firmware:** Onyx `ContentProvider` URIs and proprietary sleep/dream broadcasts are vendor-defined IPC surfaces; spoofing of unprotected OS broadcasts by another local app is mitigated via input validation, bounded parsing, and rate-limiting rather than signature permissions unavailable to third-party apps.

---

## 6. Review Cadence

Review and update this threat model whenever adding:
1. A new reader integration, file parser, or local patch writer.
2. A new exported Android component, dynamic broadcast receiver, or manifest permission.
3. A new network endpoint, third-party SDK, or build/distribution flavor.
