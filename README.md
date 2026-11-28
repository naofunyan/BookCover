<div align="center">

  <img src="docs/logo.svg" width="160" alt="BooxCover Logo" />

<br/>

[![Android](https://img.shields.io/badge/Platform-Android-4A8BBE?style=for-the-badge&logo=android&logoColor=white)](https://github.com/naofunyan/BooxCover)
[![GitHub Release](https://img.shields.io/github/v/release/naofunyan/BooxCover?style=for-the-badge&color=D25252&v=1)](https://github.com/naofunyan/BooxCover/releases)
[![GitHub Repo stars](https://img.shields.io/github/stars/naofunyan/BooxCover?style=for-the-badge&color=D49F3E&v=1)](https://github.com/naofunyan/BooxCover/stargazers)
[![GitHub Downloads](https://img.shields.io/github/downloads/naofunyan/BooxCover/total?style=for-the-badge&color=52A772&v=1)](https://github.com/naofunyan/BooxCover/releases)

⭐️ If you find BooxCover useful, consider leaving a star to support the project ⭐️

[![Download from GitHub](https://img.shields.io/badge/Download-GitHub%20Releases-181717?style=for-the-badge&logo=github)](https://github.com/naofunyan/BooxCover/releases/latest)

</div>

## ℹ️ About

BooxCover is a free, open-source, local-first utility for Onyx Boox E-Ink devices that automatically detects your currently open book in **NeoReader** (`com.onyx.kreader`), extracts its cover artwork, and updates your standby screensaver (`Pictures/cover.png`) across all E-Ink screen sizes, aspect ratios, and firmware versions.

> [!IMPORTANT]
> * BooxCover is in active development. If you encounter any issues or have a new Boox device model to report, please let me know in the [Issues](https://github.com/naofunyan/BooxCover/issues) tab.
> * The **Google Play** build uses Storage Access Framework (SAF) and `JobScheduler` to comply with Play Store policies and may receive updates slightly later due to store review. For direct file access, instant background auto-sync, and verified in-app updates, install the **GitHub** build instead (or choose the **F-Droid** build for a 100% offline setup).

## 🛠️ Technologies

- `Kotlin`
- `Jetpack Compose (Material 3)`
- `Android SDK (API 29–36)`
- `AndroidX DocumentFile (SAF)`
- `Kotlinx Coroutines`
- `Sentry` *(opt-in, off by default — GitHub & Google Play builds only)*
- `Robolectric & JUnit 4`

## ✨ Features

Here's what you can do with BooxCover:

- **Automatic NeoReader sync:** Detects the active book in NeoReader and updates `Pictures/cover.png` automatically in the background—no manual exports needed.
- **E-Ink optimized design:** Crisp, zero-elevation brutalist UI and screensaver rendering tailored to every Onyx Boox panel size, aspect ratio, and DPI (from 6" Palma to 13.3" Tab X).
- **Flexible framing & rotation:** Switch between **Fit**, **Fill** (with interactive drag-to-crop), **Stretch**, and **Framed** modes, choose white or black margins, and rotate covers per book.
- **Reading progress overlays:** Optionally display reading progress (`%` or page count) as an **Edge Bar**, **Corner Pill**, **Footer**, or **Bookmark** with customizable placement.
- **Smart fallbacks:** When a document has no embedded cover, automatically render a clean **Typographic Cover** or your own **Custom Image** wallpaper.
- **Physical side-button controls & UI scaling:** Map physical page-turn/volume buttons (Scroll, Switch Tabs, Rotate Cover, or System Volume) and adjust UI scale (`90%`–`125%`).
- **Verified in-app updates (GitHub build):** Lightweight foreground update checks with a What's New dialog, SHA-256 + signing-certificate verification, and automatic temporary-file cleanup.

### 🗃️ Supported file formats

BooxCover supports embedded cover extraction and NeoReader fallbacks across popular e-book and document formats:

| Support Level | Formats |
| --- | --- |
| 📖 Embedded cover extraction | `.epub` (EPUB 2 & 3, XHTML/SVG) · `.pdf` (Page 1) · `.mobi` / `.azw3` / `.azw` (MOBI6, KF8, EXTH) · `.cbz` / `.zip` |
| 📝 Typographic / Custom Image fallback | `.fb2` · `.cbr` · `.txt` · `.djvu` · and other NeoReader formats |

> [!NOTE]
> If you encounter an issue with a specific format or book file, please report it in the [Issues](https://github.com/naofunyan/BooxCover/issues) tab using the `💾 Report an unsupported file format` template.

### ⚡ Sync triggers & shortcuts

Sync your cover automatically or on demand:

| Trigger | How it works |
| --- | --- |
| 🔄 Background Auto-Sync | Watches NeoReader automatically (`CoverSyncService` on GitHub/F-Droid; `JobScheduler` on Play) |
| 🎛️ Quick Settings Tile | Add and tap **Sync Cover** in the Boox Control Center |
| 🔘 NaviBall Quick Sync | Enable in Settings and assign **Open App → BooxCover** in Boox NaviBall |
| ↕️ Physical Side Buttons | Scroll pages, switch tabs, or rotate covers on 2-button Boox devices |

### 🌐 Language support

BooxCover is currently available in 🇬🇧 English and 🇻🇳 Vietnamese. If you would like to contribute to a translation, please let me know!

## 🎯 How can it be improved?

- [x] Ship signed GitHub Releases with SHA-256 + signing-certificate verified in-app updates.
- [ ] Publish BooxCover to Google Play Store.
- [ ] Publish BooxCover to F-Droid.

## 💾 Download

Check out the [latest release](https://github.com/naofunyan/BooxCover/releases) to download BooxCover. Choose the build flavor that fits your setup:

| Flavor | Storage Strategy | Background Auto-Sync | Network / Updates | Target Use Case |
| --- | --- | --- | --- | --- |
| **`github`** *(Default)* | Direct file path (`MANAGE_EXTERNAL_STORAGE`) | Foreground Service (`CoverSyncService`) | 24h foreground check + verified in-app updater; opt-in Sentry | Sideloaded APKs, GitHub Releases |
| **`fdroid`** | Direct file path (`MANAGE_EXTERNAL_STORAGE`) | Foreground Service (`CoverSyncService`) | 100% offline (no `INTERNET`, no Sentry) | F-Droid reproducible builds |
| **`play`** | Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`) | `JobScheduler` (`TriggerContentUri`) | Managed by Google Play; opt-in Sentry | Google Play Store compliant |

1. Install `BooxCover-vX.Y.Z-github.apk` on your Onyx Boox device and follow the in-app setup guide to link `Pictures/cover.png` in **Boox Screensaver**.
2. If you enable **Background Auto-Sync**, exclude BooxCover from **BOOX App Freeze** (accessible directly from BooxCover Settings).

<details>
<summary>🔐 Verifying Downloads (SHA-256, Sigstore Cosign, SLSA & Signing Certificate)</summary>

Because the `github` flavor requests `MANAGE_EXTERNAL_STORAGE`, you can independently verify every sideloaded APK before installing it:

#### 1. Verify SHA-256 checksum and its Sigstore signature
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

#### 2. Verify GitHub SLSA Build Provenance
Using the [GitHub CLI (`gh`)](https://cli.github.com/):

```bash
gh attestation verify BooxCover-vX.Y.Z-github.apk --repo naofunyan/BooxCover
```

#### 3. Verify the APK Signing Certificate Fingerprint
Every signed GitHub Release publishes `signing-cert-sha256.txt` and prints the signing certificate SHA-256 in the release notes. Using Android SDK `apksigner`:

```bash
apksigner verify --print-certs BooxCover-vX.Y.Z-github.apk
```

Confirm that `Signer #1 certificate SHA-256 digest` matches `signing-cert-sha256.txt` from the official release.

To report a security vulnerability privately, please use [GitHub Security Advisories](https://github.com/naofunyan/BooxCover/security/advisories/new).

</details>

<details>
<summary>⚙️ CI/CD Workflows & Release Secrets (Maintainers / Self-Building)</summary>

The repository includes two SHA-pinned GitHub Actions workflows:

- **Continuous Integration ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)):** Runs Gradle Wrapper validation, Android Lint (`lintGithubDebug lintPlayDebug lintFdroidDebug`), unit tests & flavor compliance guardrails across all flavors (`./gradlew test`), `verifyShippedLicenses`, release compilation checks, Trivy SCA (`sca-scan`), Gitleaks full-history secret scan (`secret-scan`), Dependency Review, and CodeQL (`github` + `play`) on JDK 21 (bytecode target Java 17).
- **Release & Publish ([`.github/workflows/release.yml`](.github/workflows/release.yml)):** Triggers on SemVer `v*` tags, builds & signs `BooxCover-<tag>-github.apk`, `BooxCover-<tag>-play.apk`, and `BooxCover-<tag>-play.aab` (plus verifies `assembleFdroidRelease`), generates SLSA build provenance attestations, signs `checksums-sha256.txt` with keyless Sigstore Cosign, and publishes the GitHub Release.

Configure these repository secrets under **Settings → Secrets and variables → Actions** for signed releases:

| Secret Name | Description | Example / Generation Command |
| --- | --- | --- |
| `KEYSTORE_BASE64` | Base64-encoded release `.jks` or `.keystore` file | `base64 -w 0 release.jks` (Linux/macOS) or `[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks"))` (PowerShell) |
| `KEYSTORE_PASSWORD` | Password for the keystore file | `myKeystorePassword` |
| `KEY_ALIAS` | Key alias name | `booxcover-key` |
| `KEY_PASSWORD` | Password for the key alias | `myKeyPassword` |
| `SENTRY_DSN` | Optional Sentry DSN for opt-in crash reporting on `github` and `play` builds (`fdroid` ignores it) | `https://<key>@<org>.ingest.sentry.io/<project>` |

> All four keystore secrets are **mandatory** for tagged releases—if any signing secret is missing or invalid, `.github/workflows/release.yml` fails closed and refuses to publish unsigned binaries.

</details>

## 🔒 Privacy & Security

BooxCover is local-first—your books, titles, authors, and reading progress stay strictly on your device. See [`PRIVACY_POLICY.md`](PRIVACY_POLICY.md) for full details per distribution flavor, [`.github/SECURITY.md`](.github/SECURITY.md) for our vulnerability disclosure policy, [`docs/threat-model.md`](docs/threat-model.md) for the threat model, [`docs/incident-response.md`](docs/incident-response.md) for rollback & incident procedures, and report security vulnerabilities privately via [GitHub Security Advisories](https://github.com/naofunyan/BooxCover/security/advisories/new).

## 📄 License

BooxCover is free, open-source software licensed under the **GNU General Public License v3.0 or later** (`GPL-3.0-or-later`). See [`LICENSE`](LICENSE) for the full license text.

## ⚖️ Disclaimer & Liability

This application is provided "AS IS" and used at your own risk. The developers and contributors are not liable for any claims, damages, or other liability—including any legal consequences—arising from or in connection with the software or its use. All responsibility for outcomes rests entirely with the user.

BooxCover is an unofficial, independent app and is not affiliated with or endorsed by Onyx International Inc. ONYX, BOOX, ONYX BOOX, and NeoReader are trademarks of Onyx International Inc.
