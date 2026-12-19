# P4 Update distribution: evidence record

- Question: can the phone install a signed update from a GitHub-Release-style
  source safely, and can the watch be updated over wireless ADB without data
  loss?
- Verdict: PENDING. The emulator checks pass. The Galaxy A14 5G checks have not
  run, because the A14 is busy with the P2 runs until about 26 December.
- Prototype commit: `043d52f`
- Devices: emulator `t1dy-phone-34` (Android 14, API 34, Google Play image,
  `UE1A.230829.036.A4`); emulator `t1dy-wear-34` (Wear OS 5, Android 14,
  API 34, `AW2A.240422.007.E8`).
- Run dates: 2026-12-19, CET.
- Reproduce: from `prototypes/`, `./gradlew :update:core:test :update:tools:test`,
  `ANDROID_SERIAL=emulator-5554 ./gradlew :update:data:connectedDebugAndroidTest`,
  `scripts/update-check.sh emulator-5554` and
  `scripts/update-watch.sh emulator-5554` (see the
  [prototype README](../../../prototypes/update/README.md)).
- Affected requirements: R-049, R-050, Q3.
- Follow-up ADR: pending.

## Method

A local server serves release folders like a GitHub Release: the release URL
redirects to an asset host that supports Range requests. Each release has an
APK, `manifest.json` (package, version, size, SHA-256, signing certificate)
and `manifest.json.sig` (ECDSA P-256). The phone app checks the manifest
signature first, then downloads with resume, checks size and SHA-256, checks
that the APK signing certificate equals the installed app's and the manifest's,
makes a pre-update backup, and only then opens a `PackageInstaller` session
with `USER_ACTION_REQUIRED`. For the watch, the host does the same checks and
then runs `adb install -r`. Faults are injected with flag files: a failing
backup and a migration that fails after it dropped the old table.

## Measurements

All thresholds are pass or fail checks of the criteria; none is a spec value.

| Check | Device | Result |
| --- | --- | --- |
| Tampered package rejected before the installer starts | phone emulator | pass: `INTEGRITY`, no installer session |
| Bad manifest signature rejected before the installer starts | phone emulator | pass: `BAD_SIGNATURE`, no installer session, no request for the APK |
| APK signed with another certificate rejected | phone emulator | pass: `WRONG_CERTIFICATE`, no installer session |
| Interrupted download resumes and completes | phone emulator | pass: cut at 1,172,047 of 3,516,143 bytes, resumed from 1,172,047 |
| Two update requests at once start one flow | phone emulator | pass: the second was refused as busy, one installer session |
| Install needs an explicit user confirmation | phone emulator | pass: installer asked; still version 1 after 10 s without a tap |
| App data survives the update | phone emulator | pass: 20 of 20 rows, same content hash, schema 1 to 2 |
| A failed pre-update backup stops the update | phone emulator | pass: `backup_failed`, no installer session |
| A failed migration is restored from the backup | phone emulator | pass: 20 of 20 rows, same content hash, schema 1 |
| Watch: wrong APK signature refused before the ADB install | Wear emulator | pass: the host refused the certificate, no `adb install` ran, still version 1 |
| Watch: update over ADB keeps data | Wear emulator | pass: 20 of 20 rows, same content hash |
| Watch: failed migration restored | Wear emulator | pass: 20 of 20 rows, same content hash |
| Each phone check | Galaxy A14 5G | NOT RUN |

The JVM tests (19) and the recovery tests on the emulator (5) pass. The
recovery tests fail on a version without the restore and the backup fault.

## Limitations

- **No physical device yet.** Every phone check still has to run on the A14
  (Android 15, Samsung). A check that did not run does not count as a pass.
- **Play Protect.** On the Play Store emulator image, after the installer
  confirmation, Play Protect showed "App scan recommended" for the not yet
  known app. "More details", then "Install without scanning" let the install
  continue without sending the APK to Google. In one run this came on both
  updates, in the next on the first only. Users will see these extra steps; R-049
  allows them, but the UX must explain them.
- **Watch over emulator ADB only.** The Wear emulator is reached through the
  emulator's ADB bridge, not wireless debugging on a Galaxy Watch 7. The
  physical watch is an untested gap.
- **HTTP on 127.0.0.1.** The server is plain HTTP through `adb reverse`. GitHub
  serves HTTPS with a redirect to another host; the client follows redirects
  and refuses a downgrade from HTTPS to HTTP, but no real GitHub Release was
  used (hard limit).
- **No rollback of the app.** Android cannot downgrade without uninstalling.
  After a failed migration the new version runs on the restored old-schema
  data and retries the migration on its next start.
- **Confirmation tap by script.** The tap is automated. The evidence for "no
  silent install" is the installer's request for user action, and that the app
  stayed on version 1 without the tap.
- **R-050 channels** were not tested; isolating the channels is not part of
  this prototype.

## Verdict reasoning

Pending. Every emulator check passes, and Android offers an in-app install path
with explicit user confirmation, so the stop condition does not hold. The
verdict waits for the same checks on the A14.
