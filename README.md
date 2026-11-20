# BooxCover

Universal NeoReader Dynamic Screensaver for Onyx Boox E-Ink devices.

BooxCover automatically detects the active book inside NeoReader (`com.onyx.kreader`), extracts its cover artwork, and dynamically updates the Boox standby screensaver across all E-Ink screen sizes, aspect ratios, and firmware versions.

---

## Architecture & Flavors

BooxCover uses a three-flavor distribution architecture:

| Flavor | Storage Strategy | Background Auto-Sync | Network / Telemetry | Target Use Case |
|---|---|---|---|---|
| **`github`** (Default) | Direct file path (`MANAGE_EXTERNAL_STORAGE`) | Foreground Service (`CoverSyncService`) | GitHub Releases check + opt-out Sentry crashes | Sideloaded APKs, GitHub Releases |
| **`fdroid`** | Direct file path (`MANAGE_EXTERNAL_STORAGE`) | Foreground Service (`CoverSyncService`) | 100% offline (no `INTERNET`, no Sentry) | F-Droid reproducible builds |
| **`play`** | Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`) | `JobScheduler` (`TriggerContentUri`) | Opt-out Sentry crashes | Google Play Store compliant |

---

## CI/CD Workflow

The repository includes an automated GitHub Actions release pipeline located in [`.github/workflows/release.yml`](.github/workflows/release.yml):

* **Trigger**: Only triggers when you push a new version tag matching `v*` (e.g. `v0.5.0-alpha`, `v1.0.0`), or manually via the GitHub Actions **Run workflow** button (`workflow_dispatch`). **Everyday git pushes to branches do NOT trigger any workflows.**
* **Quality Gate**:
  * Gradle Wrapper checksum verification (`wrapper-validation`).
  * JDK 17 (Temurin) setup with official Gradle caching.
  * Android Lint analysis across all variants (`./gradlew lint`).
  * Unit test suite execution across all variants (`./gradlew test`).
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

## Configuring Release Signing (GitHub Secrets)

To automatically produce cryptographically signed APKs and AABs in the Release workflow, add the following secrets to your repository under **Settings > Secrets and variables > Actions**:

| Secret Name | Description | Example / Generation Command |
|---|---|---|
| `KEYSTORE_BASE64` | Base64-encoded release `.jks` or `.keystore` file | `base64 -w 0 release.jks` (Linux/macOS) or `[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks"))` (PowerShell) |
| `KEYSTORE_PASSWORD` | Password for the keystore file | `myKeystorePassword` |
| `KEY_ALIAS` | Key alias name | `booxcover-key` |
| `KEY_PASSWORD` | Password for the key alias | `myKeyPassword` |

> **Note:** If these secrets are not configured, the release workflow still builds and publishes unsigned release binaries (`*-unsigned.apk` / `*-unsigned.aab`).
