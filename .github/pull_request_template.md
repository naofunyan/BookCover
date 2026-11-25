## Summary
<!-- Describe what this PR changes and why. -->

## Security Checklist
Please verify all applicable items before merging:

- [ ] **Permissions:** No unnecessary permissions added; `FlavorComplianceTest` permission and exported-component allowlists remain accurate across `main`, `github`, `fdroid`, and `play`.
- [ ] **Exported Components:** Any exported activity, service, receiver, or provider validates actions, data, and extras safely and rate-limits externally triggered work.
- [ ] **Untrusted File Parsers:** Changes to EPUB/CBZ/MOBI/PDF/image parsing enforce size, entry-count, compression-ratio, dimension, XML DOCTYPE, and time/memory bounds and fail safely per file.
- [ ] **Storage & Paths:** Direct file reads canonicalize paths inside external storage roots; file writes stay scoped to `Pictures/cover.png` (or app-private storage).
- [ ] **Network & Updates:** No cleartext HTTP traffic; external URLs from APIs are validated against strict host/path allowlists; `fdroid` remains 100% offline.
- [ ] **Privacy & Telemetry:** Crash reporting remains opt-in (default off); no book titles, file paths, or user identifiers added to release logs or Sentry payloads.
- [ ] **Secrets & Supply Chain:** No keys, tokens, DSNs, or keystores committed; any new GitHub Actions are pinned by full commit SHA; Gradle dependency changes update `gradle/verification-metadata.xml` if enabled.

## Verification
- [ ] `./gradlew test` passes across all flavors
- [ ] `./gradlew lintGithubDebug lintPlayDebug lintFdroidDebug` passes
- [ ] `./gradlew assembleGithubRelease assemblePlayRelease assembleFdroidRelease` succeeds
