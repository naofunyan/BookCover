# Release Signing Key Backup & Rotation Runbook

## 1. Offline Keystore Backup Checklist
- Store the production `.jks` / `.keystore` file in **at least two encrypted offline locations** (e.g., encrypted hardware drive + password manager attachment).
- Store `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` in a password manager protected by strong 2FA.
- Never commit `.jks`, `.keystore`, or `local.properties` to git.
- For the **`play`** flavor, enroll in **Google Play App Signing** so Google manages the final Play distribution key and your local key acts only as a rotatable upload key.

## 2. Inspecting the Public Certificate Fingerprint
The Release workflow automatically extracts the public SHA-256 certificate fingerprint from the keystore and publishes it in `signing-cert-sha256.txt` (covered by the Cosign-signed `checksums-sha256.txt`) and in the GitHub Release notes.

You can also inspect it locally at any time:

```bash
# From the keystore directly:
keytool -list -v -keystore release.jks -alias <KEY_ALIAS> | grep "SHA256:"

# Or from a signed release APK:
apksigner verify --print-certs BooxCover-vX.Y.Z-github.apk
```

## 3. Emergency Key Compromise Procedure
If you suspect the GitHub release keystore or GitHub Actions signing secrets were exposed:

1. **Revoke & secure access immediately**
   - Rotate GitHub account password, review active sessions, personal access tokens, SSH keys, and verify 2FA is active.
   - Delete `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` from **Settings → Secrets and variables → Actions**.
   - Audit GitHub Actions logs, recent releases, and git tags (`git tag -l`) for unauthorized changes.

2. **Generate a new release keystore**
   ```bash
   keytool -genkeypair -v \
     -keystore booxcover-release-v2.jks \
     -keyalg RSA -keysize 4096 \
     -validity 10000 \
     -alias booxcover-release-v2
   ```
   Back up the new keystore offline immediately before uploading it to GitHub Secrets.

3. **Handle Android upgrade compatibility**
   - **Direct APK (`github` flavor):** Changing signing keys without an APK Signature Scheme v3 lineage breaks in-place updates; users must uninstall the compromised build and install the new signed APK cleanly. (For planned, non-compromise rotations, use `apksigner rotate` to generate a v3 signing lineage.)
   - **Google Play (`play` flavor):** Request an **Upload Key Reset** in Google Play Console → *App Integrity → App signing* using the new public certificate `.pem`. Existing Play users continue receiving seamless updates.

4. **Publish disclosure & new fingerprint**
   - Publish a GitHub Security Advisory detailing affected versions/hashes.
   - Tag and ship a fresh release — the Release workflow will automatically publish the new `signing-cert-sha256.txt`, SLSA provenance (`gh attestation verify`), and Sigstore Cosign bundle.

## 4. Rotating `SENTRY_DSN`
If a Sentry project DSN is rotated or compromised:
1. In **Sentry → Project Settings → Client Keys (DSN)**, generate a new DSN and disable/delete the old key.
2. Update `SENTRY_DSN` under GitHub **Settings → Secrets and variables → Actions**.
3. If `SENTRY_DSN_DEBUG` was used locally in `local.properties`, update or remove it separately (never reuse the production DSN for debug builds).
4. Ship a new release tag so `github` and `play` builds pick up the new DSN.

## 5. Rotation & Rollback Rehearsal Log
Record periodic dry-run rehearsals of key rotation (test keystore / Play upload key reset flow) and release rollback (`docs/incident-response.md`):

| Date | Drill Type | Scope / Environment | Outcome | Notes |
|---|---|---|---|---|
| 2026-11-28 | Release Pipeline + Rollback | `v1.0.0-rc.1` Pre-release (`github`/`play`) | Passed | Verified signed `release.yml` build, Cosign checksums, SLSA provenance; updated `docs/incident-response.md` to match GitHub Web UI (`Pre-release` / `Delete`) and `gh release edit --draft`. |
| 2026-11-28 | Key Rotation | Throwaway 4096-bit RSA `.jks` in `%TEMP%` | Passed | Verified `keytool -genkeypair`, base64 encode/decode round-trip, SHA-256 fingerprint extraction, and secure cleanup. |
