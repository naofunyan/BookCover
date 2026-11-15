# Legacy UI Backup (`v0.5.0-alpha` / commit `0180152`)

This directory preserves a complete snapshot of BooxCover's original 8-card E-Ink UI before replacing it with the new consumer-friendly UI.

Because `backup/` lives outside `app/src/`, Gradle will **not** compile these files into the APK/AAB, avoiding duplicate class errors while keeping the code readily accessible for reference, reuse, or restoration.

## Included Files

| Backup File | Original Location | Purpose |
|---|---|---|
| `MainActivity.kt` | `app/src/main/java/com/booxcover/app/MainActivity.kt` | Original `MainActivity` and 8-card `MainScreen` composable, including all state management, launchers, sync triggers, and crop/preview logic |
| `ui/theme/EinkTheme.kt` | `app/src/main/java/com/booxcover/app/ui/theme/EinkTheme.kt` | High-contrast monochrome E-Ink theme (`EinkTheme`, `NoIndication`, `EinkCard`, `EinkButton`, `EinkMonospaceBox`, `EinkBadge`, `EinkToggleOptionButton`) |
| `Phase0DiagnosticActivity.kt` | `app/src/main/java/com/booxcover/app/Phase0DiagnosticActivity.kt` | Low-level Phase 0 diagnostic suite activity |
| `AndroidManifest.xml` | `app/src/main/AndroidManifest.xml` | Activity declarations, permissions, and Quick Settings Tile registration |
| `res/values/strings.xml` | `app/src/main/res/values/strings.xml` | App strings and Quick Tile labels |
| `res/drawable/*` | `app/src/main/res/drawable/` | Launcher and Quick Settings Tile vector icons |

## Ways to Reuse the Old UI Later

1. **Reference Wiring & Logic**: Use `MainActivity.kt` to copy tested ActivityResultLaunchers (SAF picker, permission requests, wallpaper picker, notification permission), coroutine debounce rendering, and `AutoSyncController` wiring into the new UI.
2. **Keep as a Hidden Legacy / Debug Screen**: You can later rename `MainActivity` inside a copy of `MainActivity.kt` to `LegacyUiActivity` (registered with `android:exported="false"` in `AndroidManifest.xml`) and launch it from the hidden developer gesture if you want access to the old 8-card view alongside the new UI.
3. **Full Restore**: Copy the files back to their original paths under `app/src/main/`, or revert via git (`git checkout 0180152 -- app/src/main/`).
