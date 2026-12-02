# Security Policy

## Supported Versions

Security updates are provided for the **latest release** only.

## Reporting a Vulnerability

**Please do not report security vulnerabilities through public GitHub Issues.**

If you discover a security or privacy issue in BookCover, please report it privately via:

- **Preferred:** [GitHub Security Advisories](https://github.com/naofunyan/BookCover/security/advisories/new)
- **Email:** [naofunyan@gmail.com](mailto:naofunyan@gmail.com)

Please include:
- A clear description of the issue and its potential impact.
- App version, flavor (`github`, `play`, or `fdroid`), and Android/Boox firmware version.
- Minimal steps to reproduce or a proof-of-concept (without sharing third-party credentials).

## Response & Disclosure

As a solo-maintained project, I handle security reports on a best-effort basis. I aim to acknowledge reports within a few days, investigate and coordinate a fix, and publish a signed patch release along with a GitHub Security Advisory once resolved.

## In-Scope Security Surfaces

- **Document & Image Parsers:** `EPUB`, `PDF`, `CBZ`, `MOBI`/`AZW3`, XML/OPF parsing, and bitmap decoding.
- **Storage Boundaries:** Direct storage root restrictions, Storage Access Framework (SAF) access, and screensaver output path confinement.
- **In-App Updater (`github` flavor):** Release URL/redirect allowlists, SHA-256 checksum verification, signing certificate checks, and anti-downgrade protection.
- **Exported Android Components & IPC:** Activities, Quick Settings tile, broadcast receivers, and Onyx `ContentProvider` queries.
- **Crash-Reporting Privacy Scrubbing (`github` & `play` flavors):** Opt-in Sentry reporting and on-device redaction of file paths, book titles, and URIs.
