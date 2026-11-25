# BooxCover

Universal NeoReader Dynamic Screensaver for Onyx Boox E-Ink devices.

BooxCover automatically detects the active book inside NeoReader (`com.onyx.kreader`), extracts its cover artwork, and dynamically updates the Boox standby screensaver across all E-Ink screen sizes, aspect ratios, and firmware versions.

---

## Supported Formats

- **Embedded Cover Extraction:** `EPUB` (EPUB 2 & 3, XHTML/SVG wrappers), `PDF` (page 1 rendered on pure white canvas), `MOBI` / `AZW3` / `AZW` (PalmDB MOBI6, KF8, dual-format EXTH 121, and EXTH 100 author fallback), and `CBZ` / `ZIP` (natural-sorted comic pages).
- **NeoReader Fallback Support:** All other NeoReader formats (such as `FB2`, `CBR`, `TXT`, `DJVU`) are detected automatically and rendered using your configured **Typographic Cover** or **Custom Image** fallback.

---

## Architecture & Flavors

BooxCover uses a three-flavor distribution architecture:

| Flavor | Storage Strategy | Background Auto-Sync | Network / Telemetry | Target Use Case |
|---|---|---|---|---|
| **`github`** (Default) | Direct file path (`MANAGE_EXTERNAL_STORAGE`) | Foreground Service (`CoverSyncService`) | GitHub Releases check + opt-out Sentry crashes | Sideloaded APKs, GitHub Releases |
| **`fdroid`** | Direct file path (`MANAGE_EXTERNAL_STORAGE`) | Foreground Service (`CoverSyncService`) | 100% offline (no `INTERNET`, no Sentry) | F-Droid reproducible builds |
| **`play`** | Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`) | `JobScheduler` (`TriggerContentUri`) | Opt-out Sentry crashes | Google Play Store compliant |

---

## CI/CD Workflows

The repository includes two GitHub Actions workflows:

### 1. Continuous Integration ([`.github/workflows/ci.yml`](.github/workflows/ci.yml))
* **Trigger**: Runs automatically on Pull Requests, pushes to `main`, or manually via **Run workflow** (`workflow_dispatch`).
* **Checks**:
  * Gradle Wrapper checksum verification (`wrapper-validation`).
  * JDK 21 (Temurin) build/test runtime (APK bytecode target remains Java 17).
  * Android Lint across all flavors (`./gradlew lintGithubDebug lintPlayDebug lintFdroidDebug --continue`).
  * Unit tests across all three flavors (`./gradlew test --continue`), including EN/VI string parity and flavor manifest compliance guardrails.
  * Release compilation check across all three flavors (`./gradlew assembleGithubRelease assemblePlayRelease assembleFdroidRelease`).
  * Archives Lint and unit test HTML reports as workflow artifacts.

### 2. Release & Publish ([`.github/workflows/release.yml`](.github/workflows/release.yml))
* **Trigger**: Triggers when you push a new version tag matching `v*` (e.g. `v0.5.0-alpha`, `v1.0.0`), or manually via the GitHub Actions **Run workflow** button (`workflow_dispatch`).
* **Quality Gate**:
  * Gradle Wrapper checksum verification (`wrapper-validation`).
  * JDK 21 (Temurin) setup with official Gradle caching.
  * Android Lint analysis across all flavors (`./gradlew lintGithubDebug lintPlayDebug lintFdroidDebug --continue`).
  * Unit test suite execution across all flavors (`./gradlew test --continue`).
  * Verifies `fdroid` release compilation (`assembleFdroidRelease`).
  * Archives quality reports (Lint HTML and unit tests) as workflow artifacts.
* **Release Binaries**:
  * `BooxCover-<tag>-github.apk` (Direct storage access via `MANAGE_EXTERNAL_STORAGE` for sideloading).
  * `BooxCover-<tag>-play.apk` (SAF compliant).
  * `BooxCover-<tag>-play.aab` (Google Play App Bundle).
* **Signing & Publishing**:
  * Signs binaries cryptographically if keystore secrets are configured (or outputs clearly labeled unsigned binaries if not configured).
  * Computes SHA-256 checksums (`checksums-sha256.txt`).
  * Automatically creates a GitHub Release with generated release notes, attached APKs/AAB, and checksums.
  * Automatically detects and marks pre-releases (`-alpha`, `-beta`, `-rc`).

---

## Configuring Release Secrets (GitHub Secrets)

To automatically produce cryptographically signed APKs and AABs (and optionally wire Sentry crash reporting for `github` and `play` builds) in the Release workflow, add the following secrets to your repository under **Settings > Secrets and variables > Actions**:

| Secret Name | Description | Example / Generation Command |
|---|---|---|
| `KEYSTORE_BASE64` | Base64-encoded release `.jks` or `.keystore` file | `base64 -w 0 release.jks` (Linux/macOS) or `[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks"))` (PowerShell) |
| `KEYSTORE_PASSWORD` | Password for the keystore file | `myKeystorePassword` |
| `KEY_ALIAS` | Key alias name | `booxcover-key` |
| `KEY_PASSWORD` | Password for the key alias | `myKeyPassword` |
| `SENTRY_DSN` | Optional Sentry DSN for opt-out crash reporting on `github` and `play` releases (`fdroid` ignores it) | `https://<key>@<org>.ingest.sentry.io/<project>` |

> **Note:** If the keystore secrets are not configured, the release workflow still builds and publishes unsigned release binaries (`*-unsigned.apk` / `*-unsigned.aab`).
