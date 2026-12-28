# Security Policy

## Supported Versions

Security updates are provided for the **latest release** only.

## Reporting a Vulnerability

**Please do not report security vulnerabilities through public GitHub Issues.**

If you discover a security or privacy issue in BookCover, please report it privately via:

- **Preferred:** [GitHub Security Advisories](https://github.com/naofunyan/BookCover/security/advisories/new)
- **Email:** [naofunyan@gmail.com](mailto:naofunyan@gmail.com)

Please include:
- A clear description of the issue and its potential impact.
- App version, flavor (`github`, `play`, or `fdroid`), and Android/Boox firmware version.
- Minimal steps to reproduce or a proof-of-concept (without sharing third-party credentials).

## Response & Disclosure

As a solo-maintained project, I handle security reports on a best-effort basis. I aim to acknowledge reports within a few days, investigate and coordinate a fix, and publish a signed patch release along with a GitHub Security Advisory once resolved.

## Security Incidents & Verification

- Confirmed security advisories, affected version ranges, and compromised-release notices are published via [GitHub Security Advisories](https://github.com/naofunyan/BookCover/security/advisories) and GitHub Release notes.
- Because Android enforces monotonic `versionCode` upgrades (and the `github` updater rejects downgrades), emergency rollbacks are shipped as **forward-versioned** signed releases rather than in-place downgrades.
- You can verify official release authenticity against the published `signing-cert-sha256.txt`, `checksums-sha256.txt`, `checksums-sha256.txt.sigstore.json` (keyless Cosign), and SLSA build provenance attestations (`gh attestation verify`).
- See [THREAT_MODEL.md](THREAT_MODEL.md) for the project's trust boundaries, assets, and STRIDE controls.

## In-Scope Security Surfaces

- **Document, Sidecar & Image Parsers:** `EPUB`, `PDF`, `CBZ`, `MOBI`/`AZW3`, XML/OPF parsing (`OpfXmlParser`), local sidecar covers (`SidecarCoverResolver`), bitmap decoding (`BitmapDecodeUtils`, `EinkImageOptimizer`), KOReader Lua table parsing (`LuaTableMiniParser`), Librera JSON profile parsing (`LibreraSource`), and Readest cover detection (`ReadestSource`).
- **Storage Boundaries & Local Patch Management:** Direct storage canonical-root/symlink restrictions (`DirectFileStorageAccessor`, `LibreraSource`, `ReadestSource`), Storage Access Framework (SAF) boundaries (`SafStorageAccessor`), screensaver output path confinement (`ScreensaverWriter`), and KOReader live-progress patch management (`koreader/patches/2-bookcover-live-progress.lua` on `github`/`fdroid`).
- **In-App Updater (`github` flavor):** Release URL/redirect allowlists, SHA-256 checksum verification (`checksums-sha256.txt`), signing certificate checks, size caps, and anti-downgrade protection (`GithubAppUpdateInstaller`).
- **Exported Android Components & IPC:** Exported activities/services/receivers, Quick Settings tiles (`QuickSyncTileService`, `PrivacyModeTileService`), rate-limited `RECEIVER_EXPORTED` dynamic broadcast receivers (`CoverSyncService`, `PlayLiveAutoSyncObserver`, `ForegroundReaderTracker`), and Onyx `ContentProvider` queries.
- **Privacy Scrubbing & Release Logging:** Opt-in Sentry on-device redaction (`CrashReporter`), R8 release log stripping (`Log.v`/`Log.d`/`Log.i`) and sanitized `Log.w`/`Log.e` output, and offline network isolation in `fdroid`.
- **Build & Supply Chain:** Gradle dependency verification (`gradle/verification-metadata.xml`), locked classpaths (`app/gradle.lockfile`), Trivy/Gitleaks/CodeQL CI checks, SLSA build provenance, and Sigstore Cosign checksum signatures.
