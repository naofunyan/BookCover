<div align="center">

  <img src="assets/banner.png" width="2000" alt="BookCover Logo" />

<br/>

[![Android](https://img.shields.io/badge/Platform-Android-52A772?style=for-the-badge&logo=android&logoColor=white)](https://github.com/naofunyan/BookCover)
[![GitHub Release](https://img.shields.io/github/v/release/naofunyan/BookCover?style=for-the-badge&color=D25252&v=1)](https://github.com/naofunyan/BookCover/releases)
[![GitHub Repo stars](https://img.shields.io/github/stars/naofunyan/BookCover?style=for-the-badge&color=D49F3E&v=1)](https://github.com/naofunyan/BookCover/stargazers)
[![GitHub Downloads](https://img.shields.io/github/downloads/naofunyan/BookCover/total?style=for-the-badge&color=4A8BBE&v=1)](https://github.com/naofunyan/BookCover/releases)

⭐️ If you find BookCover useful, consider leaving a star to support the project ⭐️

<a href="https://github.com/naofunyan/BookCover/releases/latest"><img src="assets/get-it-on-github.svg" height="54" alt="Get it on GitHub" /></a>
&nbsp;
<a href="https://play.google.com/store/apps/details?id=com.naofunyan.bookcover"><img src="assets/get-it-on-google-play.svg" height="54" alt="Get it on Google Play" /></a>
&nbsp;
<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/naofunyan/BookCover"><img src="assets/get-it-on-obtainium.svg" height="54" alt="Get it on Obtainium" /></a>

</div>

## 📑 Table of Contents

- [ℹ️  About](#about)
- [✨ Features](#features)
- [💾 Installation](#installation)
- [🌐 Language support](#language-support)
- [🎯 Roadmap](#roadmap)
- [🔒 Privacy, Security & Disclaimer](#privacy-security-disclaimer)
- [📄 License](#license)

<a id="about"></a>
## ℹ️  About

BookCover is a free, open-source, local-first utility for Onyx Boox E-Ink devices that automatically detects your currently open book in **NeoReader**, **KOReader**, **Librera**, or **Readest**, extracts its cover artwork, and updates your standby screensaver across all E-Ink screen sizes and aspect ratios.

<img src="assets/about.png" width="2000" alt="BookCover About" />

### Technologies

- `Kotlin`
- `Jetpack Compose (Material 3)`
- `Android SDK (API 29–36)`
- `AndroidX DocumentFile (SAF)`
- `Kotlinx Coroutines`
- `Sentry`
- `Robolectric & JUnit 4`

<a id="features"></a>
## ✨ Features

Here's what you can do with BookCover:

- **Automatic & on-demand sync:** Updates your screensaver automatically in the background as you read, or sync anytime via the **Quick Settings Tile** or **NaviBall**.
- **Built for E-Ink:** Crisp, flat brutalist UI with adjustable scaling (90% - 125%), automatic E-Ink cover optimization, and screensaver rendering tailored to every Onyx BOOX panel size, aspect ratio, and DPI.
- **Custom layout, smart margins & rotation:** Switch between Fit, Fill, Stretch, and Framed modes, pick auto, black, or white margins, or rotate covers.
- **Reading progress & standby overlays:** Optionally display reading progress (`%` or page count) as an **Edge Bar**, **Corner Pill**, **Footer**, or **Bookmark**, plus **Complete** status and lockscreen **Contact Info** overlays.
- **Privacy Mode & exclusions:** Hide sensitive covers on standby in one tap (with an optional Quick Settings Tile), or exclude books by format, folder, or title.
- **Sidecar covers & smart fallbacks:** Reads local sidecar cover images and Calibre `metadata.opf` files, and generates a clean **Typographic Cover** or **Custom Image** fallback whenever a book has no embedded cover or uses another format.
- **Physical button controls:** Map page-turn or volume buttons to scroll, switch tabs, or rotate covers inside the app.

### Supported apps & formats

| Category | Supported |
| --- | --- |
| 📖 **Reading apps** | **NeoReader** (built-in), **KOReader**, **Librera**, **Readest** *(cover sync only)* |
| 🗂️ **File formats** | `.epub`, `.pdf`, `.mobi`, `.azw3`, `.azw`, `.cbz` / `.zip` |

> [!NOTE]
> - **Readest** syncs exported cover artwork only (Reading progress/Complete overlays and book/format exclusion rules are not available for Readest).
> - If you encounter an issue with a specific format or book file, please report it in the [Issues](https://github.com/naofunyan/BookCover/issues) tab using the `💾 Unsupported file format` template.

<a id="installation"></a>
## 💾 Installation

BookCover comes in three versions depending on how you prefer to install and use it:

| Version | File to Download | Best for | Book & Folder Access | Background Auto-Sync | Internet & Updates |
| --- | --- | --- | --- | --- | --- |
| **`github`** *(Recommended)* | `BookCover-vX.Y.Z-github.apk` | Most users installing from GitHub | Automatic (one-time full storage permission) | Instant & reliable | Built-in update checker; optional crash reports |
| **`play`** | [Google Play Store](https://play.google.com/store/apps/details?id=com.naofunyan.bookcover) | Users who prefer not granting full storage access | Manual (you choose specific folders) | Scheduled by Android (may have a brief delay) | Managed by Google Play Store; optional crash reports |
| **`fdroid`** | `BookCover-vX.Y.Z-fdroid.apk` *(or via F-Droid, coming soon)* | Users who want a **100% offline** app | Automatic (one-time full storage permission) | Instant & reliable | **Completely offline** (no internet access or crash reports) |

> [!TIP]
> **Which file should I download on GitHub Releases?**
> - Download **`BookCover-vX.Y.Z-github.apk`** to install BookCover on your Onyx Boox device (or **`BookCover-vX.Y.Z-fdroid.apk`** if you want a 100% offline version with no internet access).
> - **You can ignore the other files:** `.aab` is only for the Google Play Store (it cannot be installed directly on your Boox device), and the `.txt` / `.json` files are optional download verification files.

Install BookCover from the [Google Play Store](https://play.google.com/store/apps/details?id=com.naofunyan.bookcover) or download the APK from [GitHub Releases](https://github.com/naofunyan/BookCover/releases/latest), then follow the in-app onboarding guide to finish setup.

<a id="language-support"></a>
## 🌐 Language support

[![Translate on Crowdin](https://img.shields.io/badge/Translate_on-Crowdin-2E3340?style=for-the-badge&logo=crowdin&logoColor=white)](https://crowdin.com/project/bookcover)

BookCover is currently available in **English** and **Vietnamese**.

Would you like to help translate BookCover into your language? You can jump in anytime on [Crowdin](https://crowdin.com/project/bookcover), and if your language isn't listed yet, feel free to let me know in [Issues](https://github.com/naofunyan/BookCover/issues)!

<a id="roadmap"></a>
## 🎯 Roadmap

### v1.2.0

- [x] Automatic E-Ink cover optimization.
- [x] Smart margin fill.
- [x] Local sidecar covers & metadata.
- [x] Privacy Mode & Exclusions.
- [x] Contact Info & Complete status overlays.
- [x] Readest reading app support.
- [x] Folder Access management & live Play Store sync.

Have an idea or feature request? Feel free to share it in [Issues](https://github.com/naofunyan/BookCover/issues)!

<a id="privacy-security-disclaimer"></a>
## 🔒 Privacy, Security & Disclaimer

- **Privacy & Security:** BookCover is local-first: your books, documents, and reading progress stay on your device. Read the [Privacy Policy](PRIVACY_POLICY.md), [Security Policy](.github/SECURITY.md), and [Threat Model](.github/THREAT_MODEL.md) for details, or report vulnerabilities privately via [GitHub Security Advisories](https://github.com/naofunyan/BookCover/security/advisories/new).
- **Disclaimer & Liability:** BookCover is provided "AS IS" and used at your own risk. The developers and contributors are not liable for any claims, damages, or legal consequences arising from your use of the app; you are solely responsible for how you use it.
- **Trademarks:** BookCover is an unofficial, independent project and is not affiliated with or endorsed by Onyx International Inc., KOReader, Librera, or Readest. ONYX, BOOX, ONYX BOOX, and NeoReader are trademarks of Onyx International Inc., and KOReader, Librera, and Readest belong to their respective owners and projects. Google Play and the Google Play logo are trademarks of Google LLC.

<a id="license"></a>
## 📄 License

BookCover is free, open-source software licensed under the [GNU General Public License v3.0 or later](LICENSE) (`GPL-3.0-or-later`).
