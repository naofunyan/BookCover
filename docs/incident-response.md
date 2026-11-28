# BooxCover Incident Response, Rollback & Breach-Notification Runbook

This runbook defines the operational procedures for responding to production incidents, faulty releases, dependency vulnerabilities, and privacy/security events across all BooxCover distributions (`github`, `play`, `fdroid`).

- **Primary Security & Incident Contact:** `naofunyan@gmail.com`
- **External Vulnerability Disclosure Channel:** [GitHub Security Advisories](https://github.com/naofunyan/BooxCover/security/advisories/new)

---

## 1. 5-Phase Incident Response Runbook

### Phase 1: Detect
Monitor these signals continuously and after every release:
- **Sentry Alerts (`github-release`, `play-release`):** Spike in fatal crash rate, new unhandled exception in top-level sync/UI paths, or ANR regression.
- **CI / Security Scanners:** Trivy (`sca-scan`) `HIGH`/`CRITICAL` CVE alerts, Dependabot security alerts, Gitleaks (`secret-scan`), or CodeQL findings.
- **External Reports:** Private reports via GitHub Security Advisories, email (`naofunyan@gmail.com`), Google Form feedback, or GitHub Issues.

### Phase 2: Contain
- **Faulty Release Binary:** Follow [Section 2 (< 5-Minute Release Rollback)](#2--5-minute-release-rollback-procedure) immediately to stop further downloads and automatic in-app update prompts.
- **Suspected Signing Key / Secret Compromise:** Follow [`docs/key-rotation.md`](key-rotation.md) Section 3 immediately to delete GitHub Actions secrets, audit releases/tags, and revoke exposed credentials.
- **Sentry PII Leak:** If an unredacted crash pattern leaks sensitive paths/titles, temporarily disable/rotate the Sentry project DSN (stopping ingestion immediately) while patching `CrashReporter.scrubPrivacyData` and shipping a hotfix.

### Phase 3: Eradicate
- Reproduce the defect locally with unit/Robolectric tests (`./gradlew test`) or physical hardware (`docs/TESTING_CHECKLIST.md`).
- Identify root cause (parser edge case, OEM firmware change, dependency CVE, or workflow misconfiguration) and implement a minimal, tested fix with regression tests.

### Phase 4: Recover
- Bump both `versionCode` and `versionName` in `app/build.gradle.kts` (required because Android and `GithubAppUpdateInstaller` reject version downgrades).
- Verify all CI checks pass (`Lint`, `test`, `verifyShippedLicenses`, `sca-scan`, `secret-scan`, `CodeQL`), verify on hardware, and tag the hotfix release (`vX.Y.Z`).
- Publish clear release notes and, for security issues, publish a GitHub Security Advisory detailing affected versions and patched SHA-256 digests.

### Phase 5: Learn
- Document timeline, root cause, detection gap, and preventive action items (e.g., new guardrail in `FlavorComplianceTest` or `ParserSecurityTest`) in a blameless post-mortem tracked via GitHub Issues or release notes.

---

## 2. < 5-Minute Release Rollback Procedure

> [!IMPORTANT]
> **Android Downgrade Constraint:** Android's `PackageManager` and BooxCover's `GithubAppUpdateInstaller` block installing an APK with a lower `versionCode` than the currently installed build. **Never re-tag an older `versionCode` as a newer version.** Containment stops new installs immediately; recovery ships a forward-bumped `versionCode` revert commit.

### A. GitHub Releases (`github` flavor — target < 2 minutes)
1. **Stop `GithubUpdateChecker` from advertising the broken release:**
   - **GitHub Web UI:** Open **GitHub → Releases** for the bad tag (`vX.Y.Z`) → click **Edit** → switch **Release label** to **Pre-release** (hides it immediately from all stable installs, since `GithubUpdateChecker` ignores `prerelease: true` on non-`-` versions), or click **Delete** to remove the release and its APK assets completely (the git tag/commit remain intact).
   - **GitHub CLI (`gh`) / API (unpublish to draft without deleting assets):** Run `gh release edit vX.Y.Z --draft` (`GithubUpdateChecker.parseLatestReleaseFromJson` skips `draft: true` releases, so devices polling the GitHub API immediately fall back to the previous published release).
2. **Ship a forward-bumped revert build (if users already installed the bad version):**
   - Revert the offending commit(s) locally on `main`: `git revert <bad-commit-sha>`
   - Bump `versionCode` (`+1`) and `versionName` (e.g., `1.0.1`) in `app/build.gradle.kts`.
   - Push to `main`, verify CI green, and push annotated tag `v1.0.1` so `release.yml` builds, signs, and publishes the clean replacement APK (automatically surfacing in users' **What's New** updater).

### B. Google Play (`play` flavor — target < 5 minutes)
1. Open **Google Play Console → BooxCover → Production (or Testing track)**.
2. If using staged rollout (`< 100%`), click **Halt rollout** immediately.
3. Either resume/promote the previous known-good release track (for new installs) or upload a forward-bumped `versionCode` revert `.aab` built by `release.yml` to supersede the faulty build.

### C. F-Droid (`fdroid` flavor)
1. Tag the forward-bumped revert release (`vX.Y.Z+1`) in GitHub.
2. Open an urgent metadata update PR on `fdroiddata` disabling/marking the bad `versionCode` and pointing to the clean tag.

---

## 3. Breach-Notification Readiness

Because BooxCover has no user accounts, no cloud database, and scrubs identifying metadata from opt-in Sentry crash logs on-device, the primary personal data held by the maintainer consists of voluntary user support emails and Google Form responses.

- **Incident Owner:** Maintainer (`naofunyan@gmail.com`).
- **Triage & Assessment (0–24 hours):** Confirm whether any personal data (e.g., support emails, form submissions, or unredacted Sentry events) or release signing integrity was exposed.
- **Regulatory Notification (within 72 hours, if applicable under GDPR/UK GDPR):** If a breach involving personal data of EEA/UK residents is unlikely to be low-risk, notify the relevant supervisory authority within **72 hours** of awareness with: nature of the breach, categories/approximate number of affected individuals, contact details (`naofunyan@gmail.com`), likely consequences, and containment/remediation steps taken.
- **User Notification (without undue delay):**
  - **Direct communication exposure:** Email affected reporters directly via `naofunyan@gmail.com`.
  - **App/binary/telemetry issue:** Publish a GitHub Security Advisory, update release notes, and issue a patched version immediately.

---

## 4. Sentry Error-Tracking & Alerting Configuration

Configure the following alert rules in the **Sentry Project Settings → Alerts** for `BooxCover`:
- **Crash Spike Alert (Issue / Metric Alert):**
  - **Filter:** `environment:[github-release, play-release]`
  - **Condition:** Trigger notification to maintainer email when fatal unhandled errors exceed **10 events in 1 hour** or **> 2% crash-free session drop** (or when **any new unhandled issue** is first seen on a newly tagged release).
- **Pre-Release Verification:** Confirm Sentry plan retention remains **30 days** (Developer plan, matching `PRIVACY_POLICY.md`) and that Sentry's **Data Processing Agreement (DPA)** is accepted in Sentry Organization Settings → Legal & Compliance.

---

## 5. Blameless Post-Mortem Template

Copy this template into a GitHub Issue or release follow-up note after resolving any severity incident:

```markdown
## Post-Mortem: <Short Incident Title>

- **Incident ID / Release Tag:** <e.g., v1.0.x / INC-YYYY-MM-DD>
- **Date & Time Detected (UTC):** <YYYY-MM-DD HH:MM UTC>
- **Date & Time Resolved (UTC):** <YYYY-MM-DD HH:MM UTC>
- **Severity:** <Critical / High / Medium / Low>
- **Affected Flavors:** <github / play / fdroid>
- **Incident Owner:** <Maintainer>

### 1. User Impact & Detection Signal
- What users experienced and approximate scope.
- How it was detected (Sentry alert, CI scanner, user report, Security Advisory).

### 2. Timeline (UTC)
- `HH:MM` — Event or regression introduced (commit/tag).
- `HH:MM` — Anomaly detected.
- `HH:MM` — Containment executed (e.g., GitHub Release set to draft / Play rollout halted / key revoked).
- `HH:MM` — Forward-bumped fix verified and shipped (`vX.Y.Z`).

### 3. Root Cause & Contributing Factors (Blameless)
- Technical root cause and why existing tests or guardrails did not catch it earlier.

### 4. What Went Well / What Can Improve
- **Went well:** ...
- **Needs improvement:** ...

### 5. Action Items

| Action Item | Automated Guardrail / Test | Owner | Target Version | Status |
|---|---|---|---|---|
| <e.g., Add regression case to ParserSecurityTest> | `ParserSecurityTest.kt` | Maintainer | `vX.Y.Z` | `Open` |
```
