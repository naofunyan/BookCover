# BooxCover

Universal NeoReader Dynamic Screensaver for Onyx Boox E-Ink devices.

BooxCover automatically detects the active book inside NeoReader (`com.onyx.kreader`), extracts its cover artwork, and dynamically updates the Boox standby screensaver across all E-Ink screen sizes, aspect ratios, and firmware versions.

---

## Architecture & Flavors

BooxCover uses a dual-flavor architecture:

| Flavor | Storage Strategy | Target Use Case | Permissions |
|---|---|---|---|
| **`github`** (Default) | Direct file path access | Sideloaded APKs, GitHub Releases, F-Droid | `MANAGE_EXTERNAL_STORAGE` (Android 11+) |
| **`play`** | Storage Access Framework (SAF) | Google Play Store compliant | `ACTION_OPEN_DOCUMENT_TREE` |

---

## CI/CD Workflows

The repository includes automated GitHub Actions pipelines located in [`.github/workflows`](.github/workflows):

### 1. Continuous Integration (`ci.yml`)
Triggers automatically on every `push` or `pull_request` to `main`, and can also be triggered manually via `workflow_dispatch`.

* **Quality Gate (`lint-and-test`)**:
  * Gradle Wrapper verification (`wrapper-validation`).
  * JDK 17 (Temurin) setup with automated Gradle dependency caching.
  * Android Lint across all flavors (`lintGithubDebug`, `lintPlayDebug`).
  * Unit test suite execution (`test`).
  * Uploads HTML test reports and lint reports as workflow artifacts (retained 7 days).
* **Build Artifacts (`build-debug`)**:
  * Compiles debug APKs for both `github` and `play` flavors.
  * Computes SHA-256 checksums.
  * Publishes debug APKs (`BooxCover-github-debug.apk`, `BooxCover-play-debug.apk`) for testing.

### 2. Release & Publish (`release.yml`)
Triggers automatically on git tag pushes matching `v*` (e.g. `v0.5.0-alpha`, `v1.0.0`), or manually via `workflow_dispatch`.

* Runs release unit tests across both flavors.
* Builds production release binaries:
  * `BooxCover-<tag>-github.apk` (Direct storage access)
  * `BooxCover-<tag>-play.apk` (SAF compliant)
  * `BooxCover-<tag>-play.aab` (Google Play App Bundle)
* Signs binaries cryptographically if keystore secrets are configured (or outputs clearly labeled unsigned binaries if not configured).
* Generates `checksums-sha256.txt`.
* Automatically creates a GitHub Release with generated release notes, packaged APKs/AAB, and checksums.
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
