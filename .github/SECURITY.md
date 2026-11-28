# Security Policy

## Supported Versions

Security updates are provided for the latest release series across all three distribution flavors (`github`, `play`, and `fdroid`):

| Version | Supported |
|---|---|
| `1.0.x` | Yes |
| `< 1.0.0` | No (upgrade to `1.0.x`) |

---

## Reporting a Vulnerability

**Please do not report security vulnerabilities through public GitHub Issues.**

If you discover a security or privacy issue in BooxCover, report it privately using one of these channels:

- **Preferred:** [GitHub Security Advisories](https://github.com/naofunyan/BooxCover/security/advisories/new)
- **Email:** [naofunyan@gmail.com](mailto:naofunyan@gmail.com)

Please include:
- A clear description of the issue and potential impact.
- Affected flavor(s) (`github`, `play`, `fdroid`), app version, and Android/Boox firmware version.
- Minimal steps to reproduce or a proof-of-concept (without sharing copyrighted book files or third-party credentials).

---

## Response Targets

- **Acknowledgment:** Within **72 hours** of report receipt.
- **Initial Triage:** Within **7 days**, including severity assessment and affected release scope.
- **Coordinated Disclosure & Remediation:** Once fixed, a signed patch release (with updated SHA-256 checksums, Sigstore Cosign bundle, and SLSA build provenance) and a GitHub Security Advisory will be published.

---

## In-Scope Security Surfaces

- **Document & Image Parsers:** `EPUB`, `PDF`, `CBZ`, `MOBI`/`AZW3`, XML/OPF parsing, and bitmap decode bounds.
- **Storage Boundaries:** `DirectFileStorageAccessor` canonical root allowlist, Storage Access Framework (`SafStorageAccessor`), and `ScreensaverWriter` output confinement.
- **In-App Updater (`github` flavor):** GitHub Releases URL/redirect allowlists, SHA-256 verification, signing certificate pinning, and anti-downgrade checks (`GithubUpdateChecker` & `GithubAppUpdateInstaller`).
- **Exported Android Components & IPC:** `MainActivity`, `QuickSyncTileService`, `BootCompletedReceiver`, and Onyx `ContentProvider` queries.
- **Crash-Reporting Privacy Scrubbing (`github` & `play` flavors):** Opt-in Sentry configuration and on-device path/title/URI redaction.

For architecture and operational procedures, see [`docs/threat-model.md`](../docs/threat-model.md) and [`docs/incident-response.md`](../docs/incident-response.md).
