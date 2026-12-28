# Privacy Policy for BookCover

**Effective Date:** December 27, 2026

BookCover is provided by Naofunyan. This Privacy Policy explains how we collect, use, and share information when you use the app.

**At a glance:**

- Your books, reading data, and covers stay on your device.
- No accounts, no ads, and no analytics.
- Crash log sharing is off by default and strictly opt-in.
- The F-Droid build has no internet permission at all.

## Information We Collect

BookCover is built with a local-first architecture. It does **not** require user accounts, collect directly identifiable personal information (such as your name or email address), or track your reading habits. Depending on your distribution (`Play Store`, `GitHub`, or `F-Droid`) and settings, BookCover processes the following:

- **On-Device Reading & Book Metadata (processed locally only):** BookCover queries Onyx NeoReader’s on-device `ContentProviders` and, if you enable them, reads local history, profile, and sidecar files for KOReader, Librera, and Readest (`last-book-cover.png`), as well as local sidecar cover images and Calibre `metadata.opf` files alongside your book, solely to read: your currently active book’s file path; its title and author; your reading progress. This data and your local book files are never transmitted off your device.
- **Optional Local Preferences & Lockscreen Contact Info (processed locally only):** Privacy Mode and exclusion rules (hidden books, ignored folders, and ignored formats) and optional **Contact Info** overlay text (e.g., a name, email, or phone number you voluntarily enter to display on your standby screensaver) are stored strictly on-device in Android `SharedPreferences`, rendered only onto your local `Pictures/cover.png` when set, and never transmitted off your device.
- **Usage Access Signals (optional, off by default - GitHub & F-Droid builds only):** If you explicitly enable Usage Access in **Settings → Reading Apps**, BookCover checks Android’s on-device `UsageStatsManager` solely to see which enabled reading app was opened most recently. This signal stays strictly on your device and is never logged externally or uploaded.
- **Crash Reports (optional, off by default - Play Store & GitHub builds only):** **Share Crash Logs** is off by default and strictly opt-in under **Settings → Share Crash Logs**. If you turn it on, BookCover sends to Sentry: crash stack traces; basic technical metadata: device model, Android OS version, app version, and build distribution; never included: book titles, authors, user or device names, or reading content; on-device scrubbers also strip local file paths, `content://` / `file://` URIs, and internal IDs before anything is sent.
- **Release Update Checks & Downloads (GitHub build only):** When you open BookCover (at most once every 24 hours) or manually check for updates in Settings: your device requests the public GitHub Releases API, which sees your IP address and the app’s `User-Agent` (`BookCover/<version>`); an ETag is sent so unchanged release data isn’t downloaded again; if you choose **Download & Install**, the signed release APK and its SHA-256 checksum manifest are downloaded from GitHub.
- **User-Initiated Support & Feedback (optional - all builds):** If you voluntarily send a bug report or feedback via our Google Form, email, or GitHub Issues, we receive only what you choose to send: your message; an optional email address; any pre-filled device and display diagnostics that you can review before sending.
- **No Automatic Data Collection (F-Droid build):** The `F-Droid` distribution does not request the Android `INTERNET` permission and cannot collect or transmit any data off your device on its own.

## Permissions and Purpose

BookCover requests only the permissions required for its core functionality, scoped by distribution build:

- **Files & Storage - `MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` (GitHub & F-Droid); Storage Access Framework & `MediaStore` (Play Store):** Used strictly on-device to: read your active book file (e.g., EPUB, PDF, CBZ, MOBI, AZW3), local sidecar cover images, Calibre `metadata.opf` metadata, and Readest’s local `last-book-cover.png`; extract its cover and cache previews locally; save the rendered standby image to `Pictures/cover.png`. On GitHub and F-Droid builds, turning on KOReader also manages a small local Lua helper script in `koreader/patches/` (`2-bookcover-live-progress.lua`) so reading progress flushes before standby, and removes it when KOReader is turned off. Your files are never uploaded or transmitted off your device.
- **Package Visibility - `<queries>` for Onyx Boox & supported reading apps (all builds):** Used on Android 11+ solely to: detect whether NeoReader or supported local-file reading apps (KOReader, Librera, Readest) are installed and query Onyx NeoReader’s on-device `ContentProvider`s; open Onyx Boox system screens (Screensaver, App Freeze/Management, and NaviBall settings). BookCover does not inventory or transmit your installed apps list.
- **Usage Access - `PACKAGE_USAGE_STATS` (optional, off by default - GitHub & F-Droid builds only):** Only if you explicitly enable it in **Settings → Reading Apps**, BookCover checks Android’s on-device `UsageStatsManager` solely to tell which enabled reading app was opened most recently when breaking ties between multiple readers. This signal is never uploaded or logged externally, and the permission is omitted entirely from the Play Store build.
- **Internet - `INTERNET` (Play Store & GitHub builds only):** Used exclusively for: sending optional crash reports to Sentry, only while **Share Crash Logs** is on; checking for and downloading verified updates from GitHub Releases (GitHub build only). Network traffic is HTTPS only. The F-Droid build omits this permission entirely.
- **Install Updates - `REQUEST_INSTALL_PACKAGES` (GitHub build only):** Used solely when you tap **Download & Install** in the **What’s New** dialog to: hand an SHA-256- and signing-certificate-verified release APK to Android’s system package installer; let you confirm the installation in Android’s own system dialog. Omitted from Play Store and F-Droid builds.
- **Background Sync & Foreground Service - `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `WAKE_LOCK`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (GitHub & F-Droid builds only):** Used to: run the background reading app observer (`CoverSyncService`); briefly prevent sleep while `Pictures/cover.png` finishes rendering before the E-Ink display enters standby; let you exempt BookCover from battery restrictions so auto-sync keeps running.
- **Notifications - `POST_NOTIFICATIONS` (GitHub & F-Droid builds only):** Used solely on Android 13+ to show the foreground-service status notification that Android requires while background auto-sync is active. BookCover does not send push or marketing notifications.
- **Boot Completed - `RECEIVE_BOOT_COMPLETED` (all builds):** Used to restore background cover synchronization after a device reboot or app update: Play Store: re-arms a `JobScheduler` job; GitHub & F-Droid: restarts `CoverSyncService`; GitHub: also removes leftover update files after the app is updated.

## How We Use Information

BookCover uses information strictly for the following purposes:

- **Provide Core App Functionality (all builds):** Process book metadata and files entirely on-device to: extract book and sidecar covers; render E-Ink-optimized standby screensavers (scaling, smart margins, optional reading progress, Complete status, and Contact Info overlays); apply Privacy Mode and exclusion rules; update `Pictures/cover.png`.
- **Diagnose Crashes and Improve Stability (Play Store & GitHub builds only):** Analyze scrubbed crash reports and basic technical metadata, only while **Share Crash Logs** is on, to fix bugs across Onyx Boox devices and firmware versions.
- **Check & Install App Updates (GitHub build only):** Compare your installed version with the latest public release on GitHub Releases: in the foreground, at most once every 24 hours; or when you manually check in Settings; download a verified release APK only when you choose to update.
- **Respond to Support & Feedback (optional - all builds):** Review bug reports, device profile requests, and inquiries you voluntarily submit via email, Google Forms, or GitHub Issues.

BookCover does **not** use any information for advertising, analytics, user profiling, or cross-app tracking.

## Sharing of Information

We do **not** sell, rent, or trade your data, nor do we share it for advertising or cross-context behavioral tracking. Information is transmitted externally only in these limited circumstances:

- **Crash Reporting Provider (Play Store & GitHub builds only):** Functional Software, Inc. (Sentry): receives scrubbed crash reports and basic technical metadata, only if you opt in to **Share Crash Logs**; you can turn it on or off anytime in **Settings → Share Crash Logs**; governed by the [Sentry Privacy Policy](https://sentry.io/privacy/).
- **Update Hosting Provider (GitHub build only):** GitHub, Inc.: receives your IP address and standard HTTP request headers (including `User-Agent`) during foreground update checks, manual checks, or in-app release downloads; governed by the [GitHub Privacy Statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).
- **User-Initiated Feedback (optional - all builds):** If you contact support via email, our Google Form, or a GitHub Issue from within the app: basic device and display diagnostics (app version, device model, Android version, screen resolution/DPI) may be pre-filled for you to review and edit; nothing is transmitted until you submit the form, send the email, or post the issue; Google Form submissions are processed by Google LLC under the [Google Privacy Policy](https://policies.google.com/privacy); GitHub Issues are publicly visible and governed by the GitHub Privacy Statement.
- **Legal Requirements:** To the limited extent we hold any information, we may disclose it if required by applicable law or valid legal process, or to protect legal rights and security.

The **F-Droid build** has no internet permission and never transmits data automatically. External sharing happens only if you manually open an email client or browser link (such as our Google Form or GitHub Issues) to submit feedback.

## Data Retention

BookCover retains data only for as long as necessary for the purposes described in this Policy:

- **On-Device App Data (all builds):** Stored strictly on your device in Android `SharedPreferences` and app-private storage and cache directories: app preferences, enabled reading apps, custom reader folder paths, Privacy Mode and exclusion rules (hidden books, ignored folders, and ignored formats), optional Contact Info overlay text, and per-book framing and crop offsets; cached cover previews and custom fallback wallpapers (if set); granted Storage Access Framework (SAF) folder permissions (Play Store build); cached update info - last check time, ETag, and latest release tag, link, notes, and asset URLs (GitHub build). Clearing app data or uninstalling BookCover permanently removes these records. Clearing Contact Info removes it from future screensavers (any previously exported `Pictures/cover.png` remains in shared storage until overwritten or deleted manually). Android cloud backup and device-to-device transfer are disabled for this data.
- **Exported Standby Screensaver (all builds):** The generated `Pictures/cover.png` is saved to your shared `Pictures` directory so the Onyx Boox standby screen can display it: it stays on your device after uninstallation; delete or overwrite it manually if you no longer want it.
- **KOReader Helper Script (GitHub & F-Droid builds only):** On GitHub and F-Droid builds, `koreader/patches/2-bookcover-live-progress.lua` is automatically removed when you turn off KOReader in **Settings → Reading Apps**. If you uninstall BookCover while KOReader is still enabled, the file remains in shared storage until you delete it manually from `koreader/patches/`.
- **Temporary Update Downloads (GitHub build only):** Downloaded APK files are kept only in app-private cache and are deleted: immediately after handoff to Android’s installer; on failure or cancellation; after the app is updated.
- **Crash Reports (Play Store & GitHub builds only):** Scrubbed reports sent to Sentry are retained for up to **30 days** (per our Sentry Developer plan retention window), then automatically deleted.
- **User-Initiated Support & Feedback (optional - all builds):** Email and Google Form submissions: kept only as long as needed to resolve your inquiry (typically up to **12 months**); deleted sooner if you ask, or kept longer only if required by law; public GitHub Issues remain hosted on GitHub under GitHub’s own retention policies.

## Security

We implement technical and architectural safeguards designed to protect your data and privacy:

- **Local-First Processing (all builds):** Book files and reading metadata are processed on your device and never uploaded; preferences and cover caches stay in Android’s sandboxed app-private storage.
- **Backups Disabled (all builds):** Android auto-backup and device-transfer of app data are turned off, so preferences and caches aren’t copied to cloud backups.
- **Encryption & Verification in Transit (Play Store & GitHub builds only):** All network requests use HTTPS/TLS; cleartext HTTP is blocked and only system-trusted certificates are accepted; GitHub in-app updates are limited to HTTPS release URLs hosted on GitHub; APKs are checked against their SHA-256 checksum and your installed app’s signing certificate before installation; older (downgrade) or oversized APKs are rejected.
- **Minimized & Scrubbed Crash Reports (Play Store & GitHub builds only):** Sentry is configured with: default PII and data collection disabled (`options.dataCollection`); performance tracing off (`tracesSampleRate = 0.0`); automatic session tracking, UI/system/activity/app lifecycle breadcrumbs, screenshots, and view hierarchies off; on-device scrubbing of `device.name`, `device.id`, `serverName`, book titles, internal IDs (`uuid`), local file paths, and `content://` / `file://` URIs.
- **OS-Level Network Isolation (F-Droid build):** The F-Droid distribution omits the Android `INTERNET` permission, blocking external network transmission at the operating-system level.

While we apply these safeguards, no method of electronic transmission or device storage is 100% secure, and we cannot guarantee absolute security.

## Children’s Privacy

- **Age:** BookCover is not directed to children under 13 (or the applicable minimum age of digital consent in your jurisdiction).
- **No collection:** The app does not require accounts or collect directly identifiable personal information, and we do not knowingly collect personal information from children.
- **If you’re a parent or guardian:** If you believe a child has provided personal information to us (for example, via a support email, a Google Form submission, or a GitHub Issue), contact us using the details in **Contact Us** below so we can promptly delete it.

## Your Rights & Choices

You remain in control of your data and can exercise these choices at any time:

- **Control Share Crash Logs (Play Store & GitHub builds only):** Off by default; turn it on or off anytime in **Settings → Share Crash Logs**; turning it off immediately shuts down the Sentry client so no further reports are sent.
- **Use the Offline-Only Build (F-Droid):** Excludes the Sentry SDK and omits the Android `INTERNET` permission entirely.
- **Revoke Permissions & Delete Local Data (all builds):** In Android System Settings (or in **Settings → Reading Apps** for Usage Access) you can: revoke storage, folder (SAF), Usage Access, or notification permissions; clear local app data; uninstall BookCover. To also remove the exported `Pictures/cover.png` or `koreader/patches/2-bookcover-live-progress.lua` (if uninstalled while KOReader was enabled), delete them manually from shared storage.
- **Statutory Privacy Rights (EEA, UK, Switzerland, California, and other jurisdictions):** Depending on your location, you may have the right to: access, correct, or delete personal data we hold about you; restrict or object to certain processing; withdraw consent; lodge a complaint with your local data protection authority. California and applicable U.S. state residents are also protected from discrimination for exercising these rights.
- **Legal Basis for Processing (EEA, UK, and Switzerland):** Where the GDPR or UK GDPR applies:
  - **Consent (Art. 6(1)(a)):** Optional **Share Crash Logs** telemetry sent to Sentry (off by default; withdraw consent anytime in **Settings → Share Crash Logs**) and voluntary support/feedback communications you submit.
  - **Legitimate Interests (Art. 6(1)(f)):** Checking public GitHub Releases for app updates and security fixes in the **GitHub** build (and performing user-initiated downloads), balanced by a 24-hour throttle, ETag caching, and the zero-network **F-Droid** alternative.
  - **Performance of a Contract / Core Local Functionality (Art. 6(1)(b)):** Local on-device book metadata and cover processing (never transmitted off your device).

Because BookCover has no user accounts and scrubs identifying information from crash reports on-device, we cannot link crash logs to an individual. Statutory requests therefore apply mainly to direct communications you have sent us (such as support emails or Google Form responses where you gave an email address). To exercise any right, contact us using the details in **Contact Us** below.

## International Transfers

Book files, cover images, and reading metadata stay on your device and are never transferred internationally. Optional network features and voluntary communications may involve cross-border processing:

- **Crash Reports & Update Checks (Play Store & GitHub builds only):** While **Share Crash Logs** is on, or during GitHub update checks and downloads (GitHub build only), requests may be processed on servers operated by Functional Software, Inc. (Sentry) or GitHub, Inc. outside your country, including in the United States.
- **User-Initiated Support & Feedback (optional - all builds):** Emails, Google Form submissions (Google LLC), and public GitHub Issues may be stored on servers outside your country, including in the United States.
- **Offline-Only Build (F-Droid):** Omits the Android `INTERNET` permission and performs no international data transfers on its own.

Where data moves from the EEA, United Kingdom, or Switzerland to countries without an adequacy decision, Sentry, GitHub, and Google LLC rely on recognized safeguards, including the **EU-U.S. Data Privacy Framework (DPF)** (with UK and Swiss extensions) and **European Commission Standard Contractual Clauses (SCCs)**.

## Third-Party Services & SDKs

Depending on your build distribution and optional choices, BookCover integrates or links to:

- **Crash Reporting (Play Store & GitHub builds only):** Sentry Android SDK (`io.sentry:sentry-android`), operated by Functional Software, Inc. (d/b/a Sentry); off by default (opt-in); controllable anytime in **Settings → Share Crash Logs**; [Sentry Privacy Policy](https://sentry.io/privacy/).
- **Release Update Checks & Downloads (GitHub build only):** GitHub Releases REST API and release asset hosting, operated by GitHub, Inc.; contacted in the foreground at most once every 24 hours, on manual check, or when you tap **Download & Install**; [GitHub Privacy Statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).
- **Support & Feedback Form (optional - external browser, all builds):** Google Forms, operated by Google LLC; opened only in your external browser when you choose to send support or feedback; [Google Privacy Policy](https://policies.google.com/privacy).
- **No Embedded Third-Party Services (F-Droid build):** Excludes the Sentry SDK and makes no external network connections on its own. Optional support links open only in your separate browser or email app if you tap them.

BookCover does **not** use any advertising networks, analytics SDKs, push notification services, or cross-app tracking libraries.

## Changes to This Policy

We may update this Privacy Policy to reflect changes to BookCover, its third-party services, or applicable laws. When we do:

- Updates are published in the official project repository
- The in-app Privacy Policy screen is updated with a revised **Effective Date**
- Material changes are highlighted in release notes
- Updated terms take effect on the revised Effective Date

## Contact Us

If you have questions about this Privacy Policy, our privacy practices, or wish to submit a privacy or data deletion request, contact us:

- **Developer:** Naofunyan
- **Email (Privacy & Support):** [naofunyan@gmail.com](mailto:naofunyan@gmail.com)
- **Support & Feedback Form:** [Google Form (EN)](https://forms.gle/KePMfxMTD1xXHkwM6) / [Google Form (VI)](https://forms.gle/fzgXcTsg6gskzFNx9) (also available in-app under **Settings → Bug Report & Feedback**)
- **Website / Repository:** [https://github.com/naofunyan/BookCover](https://github.com/naofunyan/BookCover)
- **Issue Tracker (Bug Reports Only):** [https://github.com/naofunyan/BookCover/issues](https://github.com/naofunyan/BookCover/issues) *(GitHub Issues are public - please send privacy inquiries or deletion requests via email instead.)*

---

This application is provided “AS IS” and used at your own risk. The developers and contributors are not liable for any claims, damages, or other liability - including any legal consequences - arising from or in connection with the software or its use. All responsibility for outcomes rests entirely with the user.

BookCover is an unofficial, independent app and is not affiliated with or endorsed by Onyx International Inc., KOReader, Librera, or Readest (or their developers). ONYX, BOOX, ONYX BOOX, and NeoReader are trademarks of Onyx International Inc., and KOReader, Librera, and Readest belong to their respective owners and projects.
