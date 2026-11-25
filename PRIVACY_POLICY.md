# Privacy Policy for BooxCover

**Effective Date:** November 30, 2026

BooxCover is provided by naofunyan. This Privacy Policy explains how we collect, use, and share information when you use the app.

## Information We Collect

BooxCover is built with a local-first architecture. It does **not** require user accounts, collect directly identifiable personal information (such as your name or email address), or track your reading habits. Depending on your distribution (`play`, `github`, or `fdroid`) and settings, BooxCover processes the following information:

- **On-Device Reading & Book Metadata (Processed Locally Only):** BooxCover queries Onyx NeoReader’s on-device `ContentProvider`s solely to read your currently active book's file path, title, author, and reading progress. This data and your local book files remain strictly on your device and are never transmitted off-device.
- **Crash Reports (Optional, Off by Default — Google Play & GitHub builds only):** **Share Crash Logs** is **off by default** on Google Play and GitHub builds and is strictly opt-in under **Settings → Share Crash Logs**. Only if you choose to enable it, BooxCover sends crash stack traces and basic technical metadata (device model, Android OS version, app version, and build distribution) to Sentry. BooxCover does not attach book titles, authors, user/device names, or reading content to crash reports, and automated on-device scrubbers strip local file paths, `content://` / `file://` URIs, book titles, and internal IDs before transmission.
- **Manual Update Checks (GitHub build only):** When you manually tap **Check for Updates** in Settings, your device makes a request to the public GitHub Releases API, transmitting standard network metadata—specifically your IP address and the app's `User-Agent` (`BooxCover/<version>`).
- **User-Initiated Support & Feedback (Optional — All builds):** If you voluntarily submit a bug report or feedback via our Google Form, email, or GitHub Issues, we receive only the information you choose to submit (such as your message, optional email address, and any pre-filled device/display diagnostics you review before sending).
- **No Automatic Data Collection (F-Droid build):** The `fdroid` distribution does not request the Android `INTERNET` permission and cannot collect or transmit any data off your device on its own.

## Permissions and Purpose

BooxCover requests only the permissions required for its core functionality, scoped by distribution build:

- **Files & Storage (`MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` on GitHub/F-Droid; Storage Access Framework & `MediaStore` on Google Play):** Used strictly on-device to read your active book file (e.g., EPUB, PDF, CBZ), extract its cover image, cache cover previews locally, and save the rendered standby image to `Pictures/cover.png`. Local files are never uploaded or transmitted off your device.
- **Package Visibility (`<queries>` for Onyx Boox system packages & NeoReader providers — All builds):** Used on Android 11+ solely to detect the currently open book and reading progress in NeoReader and to open Onyx Boox system screens (Screensaver, App Freeze/Management, and NaviBall settings). BooxCover does not query, collect, or inventory your other installed apps.
- **Internet (`INTERNET` — Google Play & GitHub builds only):** Used exclusively to send optional crash reports to Sentry (when **Share Crash Logs** is enabled in Settings) and, on GitHub builds, to perform manual update checks against GitHub Releases. The F-Droid build omits this permission entirely.
- **Background Sync & Foreground Service (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `WAKE_LOCK`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` — GitHub & F-Droid builds only):** Used to run the background NeoReader observer (`CoverSyncService`) and briefly prevent sleep while `Pictures/cover.png` finishes rendering before the E-Ink display enters standby.
- **Notifications (`POST_NOTIFICATIONS` — GitHub & F-Droid builds only):** Used solely on Android 13+ to display the Android-required foreground service status notification while background auto-sync is active. BooxCover does not send push or marketing notifications.
- **Boot Completed (`RECEIVE_BOOT_COMPLETED` — All builds):** Used to automatically restore background cover synchronization (`JobScheduler` on Google Play; `CoverSyncService` on GitHub/F-Droid) after a device reboot.

## How We Use Information

BooxCover uses information strictly for the following purposes:

- **Provide Core App Functionality (All builds):** Process on-device book metadata and files entirely locally to extract book covers, render E-Ink-optimized standby screensavers (including scaling, dithering, and optional reading progress overlays), and update `Pictures/cover.png`.
- **Diagnose Crashes and Improve Stability (Google Play & GitHub builds only):** Analyze scrubbed crash reports and basic technical metadata while **Share Crash Logs** is enabled in Settings to identify and fix bugs across Onyx Boox devices and firmware versions.
- **Check for App Updates (GitHub build only):** Compare your installed app version against the latest public release on GitHub Releases when you manually tap **Check for Updates** in Settings.
- **Respond to Support & Feedback (Optional — All builds):** Review bug reports, device profile requests, and inquiries you voluntarily submit via email, Google Forms, or GitHub Issues.

BooxCover does **not** use any information for advertising, analytics, user profiling, or cross-app tracking.

## Sharing of Information

We do **not** sell, rent, or trade your data, nor do we share it for advertising or cross-context behavioral tracking. Information is transmitted externally only in the following limited circumstances:

- **Crash Reporting Provider (Google Play & GitHub builds only):** Functional Software, Inc. (Sentry) receives scrubbed crash reports and basic technical metadata only if you opt in to **Share Crash Logs** (**Share Crash Logs** is off by default on Google Play and GitHub builds and can be turned on or off anytime in **Settings → Share Crash Logs**). Processing is governed by the [Sentry Privacy Policy](https://sentry.io/privacy/).
- **Update Hosting Provider (GitHub build only):** GitHub, Inc. receives your IP address and standard HTTP request headers (including `User-Agent`) when you manually tap **Check for Updates** in Settings, governed by the [GitHub Privacy Statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).
- **User-Initiated Feedback (Optional — All builds):** If you choose to contact support via email, submit our Google Form, or open a GitHub Issue from within the app, basic device and display diagnostics (app version, device model, Android version, and screen resolution/DPI) may be pre-filled for you to review and edit. Nothing is transmitted until you explicitly submit the form, send the email, or post the issue. Google Form submissions are processed by Google LLC under the [Google Privacy Policy](https://policies.google.com/privacy). *(Note: GitHub Issues are publicly visible and governed by the GitHub Privacy Statement.)*
- **Legal Requirements:** To the limited extent we hold any information, we may disclose it if required by applicable law or valid legal process, or to protect legal rights and security.

The **F-Droid build** has no internet permission and never transmits data automatically—external sharing occurs only if you manually open an external email client or browser link (such as our Google Form or GitHub Issues) to submit feedback.

## Data Retention

BooxCover retains data only for as long as necessary for the purposes described in this Policy:

- **On-Device App Data (All builds):** App preferences, granted Storage Access Framework (SAF) folder URI permissions (Google Play build), per-book framing and crop offsets, and cached cover previews are stored strictly on your device in Android `SharedPreferences` and app-private cache directories. Clearing app data or uninstalling BooxCover permanently removes these local records.
- **Exported Standby Screensaver (All builds):** The generated `Pictures/cover.png` file is saved to your device's shared `Pictures` directory so the Onyx Boox system standby screen can display it. Because it lives in shared storage, it remains on your device after uninstallation until you manually delete or overwrite it.
- **Crash Reports (Google Play & GitHub builds only):** Scrubbed crash reports sent to Sentry are retained for up to **90 days** (in accordance with our Sentry project retention settings) and are automatically deleted thereafter.
- **User-Initiated Support & Feedback (Optional — All builds):** If you contact us via email or submit a Google Form response, we retain your message or submission only as long as needed to resolve your inquiry (typically up to **12 months**), unless you request earlier deletion or a longer period is required by law. If you submit a public GitHub Issue, it remains hosted on GitHub under GitHub's data retention policies.

## Security

We implement technical and architectural safeguards designed to protect your data and privacy:

- **Local-First Processing (All builds):** Book files and reading metadata are processed strictly on your device and are never uploaded to external servers. Local app preferences and cover caches are kept within Android's sandboxed app-private storage.
- **Encryption in Transit (Google Play & GitHub builds only):** All optional outbound network requests—Sentry crash reports and manual GitHub update checks—are encrypted in transit using HTTPS/TLS.
- **Minimized & Scrubbed Crash Reports (Google Play & GitHub builds only):** Sentry is configured to disable default PII and data collection (`options.dataCollection`), performance tracing (`tracesSampleRate = 0.0`), automatic session tracking, screenshots, and view hierarchies. BooxCover does not attach book titles, authors, or reading content to crash reports, and automated on-device scrubbers strip local file paths and `content://` / `file://` URIs before transmission.
- **OS-Level Network Isolation (F-Droid build):** The F-Droid distribution omits the Android `INTERNET` permission entirely, preventing external network transmission at the operating-system level.

While we apply these safeguards, no method of electronic transmission or device storage is 100% secure, and we cannot guarantee absolute security.

## Children’s Privacy

BooxCover is not directed to children under 13 (or the applicable minimum age of digital consent in your jurisdiction). The app does not require accounts or collect directly identifiable personal information, and we do not knowingly collect personal information from children.

If you are a parent or guardian and believe a child has provided personal information to us (for example, via a support email, a Google Form submission, or a GitHub Issue), please contact us using the details in the **Contact Us** section below so we can promptly delete it.

## Your Rights & Choices

You remain in control of your data and can exercise the following choices at any time:

- **Control Share Crash Logs (Google Play & GitHub builds only):** **Share Crash Logs** is off by default on Google Play and GitHub builds. You can enable or disable it at any time in **Settings → Share Crash Logs**; turning it off immediately shuts down the Sentry client and prevents any crash reports from being sent.
- **Use the Offline-Only Build (F-Droid):** You may install the F-Droid distribution of BooxCover, which excludes the Sentry SDK and omits the Android `INTERNET` permission entirely.
- **Revoke Permissions & Delete Local Data (All builds):** You can revoke storage, folder (SAF), or notification permissions, clear local app data, or uninstall BooxCover at any time through Android System Settings. *(To also remove the exported `Pictures/cover.png` file, delete it manually from your device's `Pictures` folder.)*
- **Statutory Privacy Rights (EEA, UK, Switzerland, California, and other jurisdictions):** Depending on your location, you may have the right to request access to, correction of, deletion of, or restriction of personal data we hold about you, object to certain processing, withdraw consent, or lodge a complaint with your local data protection authority. California and applicable U.S. state residents also have the right not to be discriminated against for exercising these rights.

Because BooxCover does not use user accounts and scrubs identifying information from crash reports on-device, we cannot link crash logs back to an individual user. Statutory requests therefore apply primarily to direct communications and feedback submissions you have sent us (such as support emails or Google Form responses where you provided an email address). To exercise any of these rights, please contact us using the details in the **Contact Us** section below.

## International Transfers

All book files, cover images, and reading metadata remain strictly on your device and are never transferred internationally. However, optional network features and voluntary communications may involve cross-border processing:

- **Crash Reports & Update Checks (Google Play & GitHub builds only):** While **Share Crash Logs** is enabled or when you manually tap **Check for Updates** (GitHub build only), scrubbed crash reports or update check requests may be processed on servers operated by Functional Software, Inc. (Sentry) or GitHub, Inc. outside your country of residence, including in the United States.
- **User-Initiated Support & Feedback (Optional — All builds):** If you contact us via email, submit our Google Form (operated by Google LLC), or open a public GitHub Issue, your submission may be transmitted to and stored on servers located outside your country of residence, including in the United States.
- **Offline-Only Build (F-Droid):** The F-Droid distribution omits the Android `INTERNET` permission and performs no international data transfers on its own.

Where data is transferred from the EEA, United Kingdom, or Switzerland to countries without an adequacy decision, Sentry, GitHub, and Google LLC rely on recognized legal safeguards, including participation in the **EU-U.S. Data Privacy Framework (DPF)** (with applicable UK and Swiss extensions) and **European Commission Standard Contractual Clauses (SCCs)**.

## Third-Party Services & SDKs

Depending on your build distribution and optional choices, BooxCover integrates or links to the following third-party services:

- **Crash Reporting (Google Play & GitHub builds only):** Sentry Android SDK (`io.sentry:sentry-android`), operated by Functional Software, Inc. (d/b/a Sentry), off by default (opt-in) and controllable anytime in **Settings → Share Crash Logs** — [Sentry Privacy Policy](https://sentry.io/privacy/).
- **Release Update Checks (GitHub build only):** GitHub Releases REST API, operated by GitHub, Inc., contacted only when you manually tap **Check for Updates** in Settings — [GitHub Privacy Statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).
- **Support & Feedback Form (Optional — External Browser, All builds):** Google Forms, operated by Google LLC, opened only in your external browser when you choose to submit support or feedback — [Google Privacy Policy](https://policies.google.com/privacy).
- **No Embedded Third-Party Services (F-Droid build):** The F-Droid distribution excludes the Sentry SDK and makes no external network connections on its own (optional support links open only in your separate browser or email app if you choose to tap them).

BooxCover does **not** use any advertising networks, analytics SDKs, push notification services, or cross-app tracking libraries.

## Changes to This Policy

We may update this Privacy Policy from time to time to reflect changes to BooxCover, its third-party services, or applicable laws. Any updates will be published in the official project repository and updated in the in-app Privacy Policy screen with a revised **Effective Date** (and highlighted in release notes when material changes occur). Updated terms take effect as of the revised Effective Date.

## Contact Us

If you have questions about this Privacy Policy, our privacy practices, or wish to submit a privacy or data deletion request, please contact us:

- **Developer:** naofunyan
- **Email (Privacy & Support):** [naofunyan@gmail.com](mailto:naofunyan@gmail.com)
- **Support & Feedback Form:** Available in-app under **Settings → Bug Report & Feedback**
- **Website / Repository:** [https://github.com/naofunyan/BooxCover](https://github.com/naofunyan/BooxCover)
- **Issue Tracker (Bug Reports Only):** [https://github.com/naofunyan/BooxCover/issues](https://github.com/naofunyan/BooxCover/issues) *(GitHub Issues are public—please send privacy inquiries or deletion requests via email instead.)*

---

BooxCover is an unofficial, independent app and is not affiliated with or endorsed by Onyx International Inc. ONYX, BOOX, ONYX BOOX, and NeoReader are trademarks of Onyx International Inc.
