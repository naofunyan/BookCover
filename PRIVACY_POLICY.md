# BooxCover Privacy Policy

**Effective Date:** November 18, 2026

BooxCover is built with a strict local-first privacy architecture. We do not collect, store, transmit, sell, or share any personal data, reading history, or device analytics on any external servers controlled by us.

## 1. Local Reading Metadata & Background Sync
BooxCover queries the on-device Onyx NeoReader ContentProvider (`com.onyx.content.database.ContentProvider` and `com.onyx.kreader.statistics.provider`) solely to identify your currently active book's file path, title, author, and reading progress. All manual and automated background sync processes execute strictly on your device; this metadata never leaves your device.

## 2. Storage & Book File Permissions
- **Google Play builds:** Read access is restricted to the specific book folder(s) you explicitly grant via Android's Storage Access Framework (SAF), and cover output is written via `MediaStore` to `Pictures/cover.png`.
- **GitHub and F-Droid builds:** All Files Access (`MANAGE_EXTERNAL_STORAGE`) is used strictly on-device to extract the cover from your active book file and write `Pictures/cover.png`.

## 3. On-Device Image Processing
All cover extraction (EPUB, PDF, CBZ), E-Ink canvas scaling, dithering, and reading progress overlays are processed 100% locally in device memory. Your books, reading logs, and custom fallback wallpapers are never uploaded or transmitted externally.

## 4. Network Access by Distribution
- **F-Droid distribution:** Does not request the `android.permission.INTERNET` permission and is technically incapable of making network connections.
- **Google Play & GitHub distributions:** Request `android.permission.INTERNET` for anonymous crash reporting via Sentry (enabled by default; can be turned off anytime in **Settings → Crash Reporting**).
- **GitHub distribution (updates):** Also uses `INTERNET` for the manual **CHECK UPDATE** action in Settings, querying the public GitHub Releases API (`api.github.com/repos/naofunyan/BooxCover/releases`). Standard network metadata (such as your IP address and User-Agent) is transmitted directly to GitHub, Inc. under the [GitHub Privacy Statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).

## 5. Crash Reporting & Zero Analytics
BooxCover contains no advertising SDKs, no usage analytics, and no user profiling identifiers. When Crash Reporting is enabled on Google Play or GitHub builds, only unexpected crash stack traces and basic device/app version metadata are sent to Sentry; performance tracing (`tracesSampleRate = 0.0`), PII defaults (`sendDefaultPii = false`), screenshots, and local book file paths/titles are disabled or scrubbed before sending.

## 6. Data Retention & Deletion
- **Internal App Data:** App settings, granted SAF URI permissions, per-book crop offsets, and cached cover previews are stored solely in local Android `SharedPreferences` and app-private cache storage. Clearing app data or uninstalling BooxCover permanently deletes these records.
- **Exported Standby Image:** The generated `Pictures/cover.png` file is saved to your device's shared storage so the Onyx system standby screen can read it. This file remains in your `Pictures` directory after uninstallation until you manually delete or overwrite it.

## 7. Children's Privacy
BooxCover does not knowingly collect, solicit, or process personal information from anyone, including children under the age of 13 (or the applicable age of digital consent in your jurisdiction).

## 8. Changes to This Policy & Contact
Any updates to this Privacy Policy will be published in the project repository with an updated effective date.

Questions or privacy inquiries can be submitted via GitHub Issues at [github.com/naofunyan/BooxCover/issues](https://github.com/naofunyan/BooxCover/issues) or by email at [naofunyan@gmail.com](mailto:naofunyan@gmail.com).
