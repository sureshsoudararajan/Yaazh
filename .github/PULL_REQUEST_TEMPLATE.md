## Summary
Describe what this pull request changes and why.

## Related Issues
- Fixes #

## Type of Change
- [ ] Bug fix (non-breaking change addressing an issue)
- [ ] New feature / UX improvement
- [ ] F-Droid / Packaging / Build / CI change
- [ ] Accessibility / UI / Theme polish
- [ ] Documentation / Metadata update

## Verification
- Command(s) run (e.g., `./gradlew test lintDebug assembleDebug` or `./gradlew testDebugUnitTest :core:model:test :core:common:test lintDebug assembleReleaseLike --no-daemon`):
- Real result summary:
- Unit / Robolectric tests added or updated:
- Manual / device verification (Android version, device model, widgets/notification if applicable):

## Privacy, F-Droid & Compliance Checklist
- [ ] Preserves offline-first privacy ([PRIVACY.md](PRIVACY.md)) — no telemetry, ads, or unintended background network calls.
- [ ] Zero proprietary/non-free dependencies or Google Play blobs (`dependenciesInfo` disabled for APK/AAB).
- [ ] Preserves `GPL-3.0-or-later` and LGPL-2.1+ FFmpeg compliance ([docs/FFMPEG_LICENSING.md](docs/FFMPEG_LICENSING.md)).
- [ ] No disk, MediaStore, or network I/O on the main thread (`StrictMode`-clean).
- [ ] No keystores, signing secrets, or unintended files included in the diff.
- [ ] Screenshots / changelog metadata updated if UI or `versionCode` changed.
