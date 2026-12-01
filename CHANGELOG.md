# Changelog

All notable changes to BookCover will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.0.0] - 2026-11-28

### Added
- **Multi-Flavor Distribution Architecture:**
  - `github` *(default)*: Direct storage (`MANAGE_EXTERNAL_STORAGE`), isolated `:sync` foreground service (`CoverSyncService`), verified GitHub in-app updater, and opt-in Sentry crash reporting.
  - `fdroid`: 100% offline direct-storage build with `INTERNET`, `REQUEST_INSTALL_PACKAGES`, and Sentry SDK completely omitted.
  - `play`: Google Play Store compliant Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`), `MediaStore` writer with ownership-conflict recovery, and OS `JobScheduler` (`TriggerContentUri`) background sync.
- **Book Cover Extractors & Fallbacks:**
  - Embedded cover extraction for `.epub` (EPUB 2/3, XHTML/SVG wrappers), `.pdf` (Page 1 rendered onto pure white canvas), `.mobi` / `.azw3` / `.azw` (PalmDB MOBI6, KF8, EXTH 121/100/201/202), and `.cbz` / `.zip` (natural-sorted comic pages).
  - Clean Typographic Cover and user-selected Custom Image fallbacks with EXIF orientation support and independent framing/rotation.
- **E-Ink Framing, Overlays & Hardware Integration:**
  - Fit, Fill (with interactive drag-to-crop), Stretch, and Framed modes, per-book 90° cover rotation, and White/Black margin controls.
  - Reading progress overlays (`EDGE_BAR`, `CORNER_PILL`, `FOOTER`, `BOOKMARK`) in `%` or page count.
  - Quick Settings Tile (`QuickSyncTileService` + `SyncTrampolineActivity`), NaviBall 1-tap headless sync, physical side-button actions, UI scaling (`90%`–`125%`), and English/Vietnamese localization.
- **Verified In-App Updater (`github` flavor):**
  - 24-hour throttled foreground GitHub Releases check with ETag caching, release-notes dialog, SHA-256 checksum + signing-certificate verification, `PackageInstaller.Session` handoff, and automatic cache/session cleanup.

### Security & Privacy
- Hardened ZIP/EPUB/CBZ/XML/MOBI/PDF/image parsers against zip-slip traversal, zip bombs, XXE/Billion Laughs, and OOM/oversized dimensions.
- Canonicalized `DirectFileStorageAccessor` reads to external storage roots and guarded `ScreensaverWriter` output filenames against traversal.
- Disabled cleartext HTTP globally (`network_security_config.xml`) and disabled Android cloud backups/device transfers (`allowBackup="false"`).
- Switched Sentry crash reporting to strictly opt-in (off by default) with on-device PII/path/title/URI scrubbing and separate `debug`/`release` environments.
- Isolated `LegacyUiActivity` diagnostics strictly to `debug` builds and enforced mandatory cryptographic signing, Trivy SCA, Gitleaks secret scanning, SLSA provenance, Cosign checksums, and shipped license checks in CI/Release workflows.
