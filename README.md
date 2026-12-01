<div align="center">

  <img src="assets/banner.png" width="2000" alt="BookCover Logo" />

<br/>

[![Android](https://img.shields.io/badge/Platform-Android-52A772?style=for-the-badge&logo=android&logoColor=white)](https://github.com/naofunyan/BookCover)
[![GitHub Release](https://img.shields.io/github/v/release/naofunyan/BookCover?style=for-the-badge&color=D25252&v=1)](https://github.com/naofunyan/BookCover/releases)
[![GitHub Repo stars](https://img.shields.io/github/stars/naofunyan/BookCover?style=for-the-badge&color=D49F3E&v=1)](https://github.com/naofunyan/BookCover/stargazers)
[![GitHub Downloads](https://img.shields.io/github/downloads/naofunyan/BookCover/total?style=for-the-badge&color=4A8BBE&v=1)](https://github.com/naofunyan/BookCover/releases)

⭐️ If you find BookCover useful, consider leaving a star to support the project ⭐️

<a href="https://github.com/naofunyan/BookCover/releases/latest">
  <img src="assets/get-it-on-github.svg" height="54" alt="Get it on GitHub" />
</a>

</div>

## 📑 Table of Contents

- [ℹ️  About](#about)
- [✨ Features](#features)
- [💾 Installation](#installation)
- [🖼️ BookCover in Action](#bookcover-in-action)
- [🌐 Language support](#language-support)
- [🎯 Roadmap](#roadmap)
- [🔒 Privacy, Security & Disclaimer](#privacy-security-disclaimer)
- [📄 License](#license)

<a id="about"></a>
## ℹ️  About

BookCover is a free, open-source, local-first utility for Onyx Boox E-Ink devices that automatically detects your currently open book in **NeoReader**, extracts its cover artwork, and updates your standby screensaver across all E-Ink screen sizes and aspect ratios.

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

- **Automatic & on-demand sync:** Updates your screensaver automatically in the background as you read in NeoReader, or sync anytime via the **Quick Settings Tile** or **NaviBall**.
- **Built for E-Ink:** Crisp, flat brutalist UI with adjustable scaling (90%–125%), plus screensaver rendering tailored to every Onyx BOOX panel size, aspect ratio, and DPI.
- **Custom layout & rotation:** Switch between Fit, Fill, Stretch, and Framed modes, pick black or white margins, or rotate covers.
- **Reading progress overlays:** Optionally display reading progress (`%` or page count) as an **Edge Bar**, **Corner Pill**, **Footer**, or **Bookmark** with customizable placement.
- **Wide format support & smart fallbacks:** Extracts embedded covers from `.epub`, `.pdf`, `.mobi`, `.azw3`, and `.cbz` / `.zip`. For coverless books or formats like `.fb2`, `.cbr`, `.txt` - automatically generates a **Typographic Cover** or displays your own **Custom Image**.
- **Physical button controls:** Map page-turn or volume buttons to scroll, switch tabs, or rotate covers inside the app.

> [!NOTE]
> If you encounter an issue with a specific format or book file, please report it in the [Issues](https://github.com/naofunyan/BookCover/issues) tab using the `💾 Report an unsupported file format` template.

<a id="installation"></a>
## 💾 Installation

BookCover comes in three versions depending on how you prefer to install and use it:

| Version | File to Download | Best for | Book & Folder Access | Background Auto-Sync | Internet & Updates |
| --- | --- | --- | --- | --- | --- |
| **`github`** *(Recommended)* | `BookCover-vX.Y.Z-github.apk` | Most users installing from GitHub | Automatic (one-time full storage permission) | Instant & reliable | Built-in update checker; optional crash reports |
| **`play`** | `BookCover-vX.Y.Z-play.apk` | Users who prefer not granting full storage access | Manual (you choose specific folders) | Scheduled by Android (may have a brief delay) | Managed by Google Play Store; optional crash reports |
| **`fdroid`** | *F-Droid (or build from source)* | Users who want a **100% offline** app | Automatic (one-time full storage permission) | Instant & reliable | **Completely offline** (no internet access or crash reports) |

> [!TIP]
> **Which file should I download on GitHub Releases?**
> - Download **`BookCover-vX.Y.Z-github.apk`** for the easiest setup and best experience (or **`BookCover-vX.Y.Z-play.apk`** if you prefer granting access only to specific folders).
> - **You can ignore the other files:** `.aab` is only for the Google Play Store (it cannot be installed directly on your Boox device), and the `.txt` / `.json` files are optional download verification files.

Download the APK from [GitHub Releases](https://github.com/naofunyan/BookCover/releases/latest), install it on your Onyx Boox device, and follow the in-app onboarding guide to finish setup.

<a id="bookcover-in-action"></a>
## 🖼️ BookCover in Action

<p align="center">
  <img src="assets/screenshots.png" alt="BookCover screensaver previews across Onyx Boox devices" width="2000" />
</p>

<a id="language-support"></a>
## 🌐 Language support

[![Translate on Crowdin](https://img.shields.io/badge/Translate_on-Crowdin-2E3340?style=for-the-badge&logo=crowdin&logoColor=white)](https://crowdin.com/project/booxcover)

BookCover is currently available in **English** and **Vietnamese**.

Would you like to help translate BookCover into your language? You can jump in anytime on [Crowdin](https://crowdin.com/project/booxcover), and if your language isn't listed yet, feel free to let me know in [Issues](https://github.com/naofunyan/BookCover/issues)!

<a id="roadmap"></a>
## 🎯 Roadmap

- [x] Release on GitHub.
- [ ] Support cover extraction from third-party reading apps.

Have an idea or feature request? Feel free to share it in [Issues](https://github.com/naofunyan/BookCover/issues)!

<a id="privacy-security-disclaimer"></a>
## 🔒 Privacy, Security & Disclaimer

- **Privacy & Security:** BookCover is local-first: your books, documents, and reading progress stay on your device. Read the [Privacy Policy](PRIVACY_POLICY.md) and [Security Policy](.github/SECURITY.md) for details, or report vulnerabilities privately via [GitHub Security Advisories](https://github.com/naofunyan/BookCover/security/advisories/new).
- **Disclaimer & Liability:** BookCover is provided "AS IS" and used at your own risk. The developers and contributors are not liable for any claims, damages, or legal consequences arising from your use of the app; you are solely responsible for how you use it.
- **Trademarks:** BookCover is an unofficial, independent project and is not affiliated with or endorsed by Onyx International Inc. ONYX, BOOX, ONYX BOOX, and NeoReader are trademarks of Onyx International Inc.

<a id="license"></a>
## 📄 License

BookCover is free, open-source software licensed under the [GNU General Public License v3.0 or later](LICENSE) (`GPL-3.0-or-later`).
