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
| **`github`** (Default) | Direct file path (`MANAGE_EXTERNAL_STORAGE`) | Foreground Service (`CoverSyncService`) | Manual GitHub Releases check + opt-in Sentry crashes | Sideloaded APKs, GitHub Releases |
| **`fdroid`** | Direct file path (`MANAGE_EXTERNAL_STORAGE`) | Foreground Service (`CoverSyncService`) | 100% offline (no `INTERNET`, no Sentry) | F-Droid reproducible builds |
| **`play`** | Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`) | `JobScheduler` (`TriggerContentUri`) | Opt-in Sentry crashes | Google Play Store compliant |

---

## Verifying Downloads (Security)

Because the `github` flavor requests `MANAGE_EXTERNAL_STORAGE`, you should verify every sideloaded APK before installing it:

### 1. Verify SHA-256 checksum and its Sigstore signature
Download the APK, `checksums-sha256.txt`, and `checksums-sha256.txt.sigstore.json` from the GitHub Release, then run:

```bash
# Verify the checksums file was signed by this repository's official Release workflow
cosign verify-blob \
  --bundle checksums-sha256.txt.sigstore.json \
  --certificate-identity-regexp "^https://github\\.com/naofunyan/BooxCover/\\.github/workflows/release\\.yml@refs/tags/v" \
  --certificate-oidc-issuer "https://token.actions.githubusercontent.com" \
  checksums-sha256.txt

# Verify the APK matches the signed checksum
sha256sum -c --ignore-missing checksums-sha256.txt
```

### 2. Verify GitHub SLSA Build Provenance
Using the [GitHub CLI (`gh`)](https://cli.github.com/):

```bash
gh attestation verify BooxCover-vX.Y.Z-github.apk --repo naofunyan/BooxCover
```

### 3. Verify the APK Signing Certificate Fingerprint
Every signed GitHub Release automatically publishes `signing-cert-sha256.txt` (covered by the Cosign-signed `checksums-sha256.txt`) and prints the signing certificate SHA-256 in the release notes.

Using Android SDK `apksigner`:

```bash
apksigner verify --print-certs BooxCover-vX.Y.Z-github.apk
```

Confirm that the printed `Signer #1 certificate SHA-256 digest` matches `signing-cert-sha256.txt` from the official release (and stays consistent across upgrades from previous releases).

To report a security vulnerability privately, please use [GitHub Security Advisories](https://github.com/naofunyan/BooxCover/security/advisories/new).

---

## CI/CD Workflows

The repository includes two SHA-pinned GitHub Actions workflows:

### 1. Continuous Integration ([`.github/workflows/ci.yml`](.github/workflows/ci.yml))
* **Trigger**: Runs automatically on Pull Requests, pushes to `main`, or manually via **Run workflow** (`workflow_dispatch`).
* **Checks**:
  * Gradle Wrapper checksum verification (`wrapper-validation`).
  * JDK 21 (Temurin) build/test runtime (APK bytecode target remains Java 17).
  * Android Lint across all flavors (`./gradlew lintGithubDebug lintPlayDebug lintFdroidDebug --continue`).
  * Unit tests across all three flavors (`./gradlew test --continue`), including EN/VI string parity, parser security negative tests, and flavor manifest/permission allowlist guardrails.
  * Release compilation check across all three flavors (`./gradlew assembleGithubRelease assemblePlayRelease assembleFdroidRelease`).
  * Dependency Review on Pull Requests (`actions/dependency-review-action`) and CodeQL static analysis (`java-kotlin`).
  * Archives Lint and unit test HTML reports as workflow artifacts.

### 2. Release & Publish ([`.github/workflows/release.yml`](.github/workflows/release.yml))
* **Trigger**: Triggers **only** when a SemVer version tag matching `v*` (e.g., `v1.0.0`, `v1.1.0-rc.1`) is pushed. Manual `workflow_dispatch` is disabled to reduce release surface.
* **Quality Gate & Isolated Signing (`build` job — `contents: read`)**:
  * Gradle Wrapper checksum verification (`wrapper-validation`) and strict tag format validation.
  * Android Lint analysis and unit tests across all flavors.
  * Signing secrets are scoped only to the single build-and-sign step, never exported to `GITHUB_ENV`, and the decoded keystore is shredded on step exit.
  * Verifies `fdroid` release compilation (`assembleFdroidRelease`).
* **Release Binaries**:
  * `BooxCover-<tag>-github.apk` (Direct storage access via `MANAGE_EXTERNAL_STORAGE` for sideloading).
  * `BooxCover-<tag>-play.apk` (SAF compliant).
  * `BooxCover-<tag>-play.aab` (Google Play App Bundle).
  * `signing-cert-sha256.txt` (Auto-extracted signing certificate SHA-256 fingerprint for signed releases).
  * `checksums-sha256.txt` + `checksums-sha256.txt.sigstore.json` (Sigstore keyless Cosign bundle).
* **Provenance & Publishing (`publish` job — `contents: write`, `id-token: write`, `attestations: write`)**:
  * Generates SLSA build provenance attestations (`actions/attest-build-provenance`) for every APK and AAB.
  * Signs `checksums-sha256.txt` with keyless Sigstore Cosign.
  * Publishes the GitHub Release with generated release notes and automatically marks `-alpha`, `-beta`, and `-rc` tags as pre-releases.

---

## Configuring Release Secrets (GitHub Secrets)

To automatically produce cryptographically signed APKs and AABs (and optionally wire opt-in Sentry crash reporting for `github` and `play` builds) in the Release workflow, add the following secrets to your repository under **Settings > Secrets and variables > Actions**:

| Secret Name | Description | Example / Generation Command |
|---|---|---|
| `KEYSTORE_BASE64` | Base64-encoded release `.jks` or `.keystore` file | `base64 -w 0 release.jks` (Linux/macOS) or `[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks"))` (PowerShell) |
| `KEYSTORE_PASSWORD` | Password for the keystore file | `myKeystorePassword` |
| `KEY_ALIAS` | Key alias name | `booxcover-key` |
| `KEY_PASSWORD` | Password for the key alias | `myKeyPassword` |
| `SENTRY_DSN` | Optional Sentry DSN for opt-in crash reporting on `github` and `play` releases (`fdroid` ignores it) | `https://<key>@<org>.ingest.sentry.io/<project>` |

> **Note:** If the keystore secrets are not configured, the release workflow still builds and publishes unsigned release binaries (`*-unsigned.apk` / `*-unsigned.aab`).
