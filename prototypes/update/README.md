# P4 update prototype

Answers P4 of the [evidence criteria](../../docs/evidence/prototypes/README.md#p4-update-distribution):
can the phone install a signed update from a GitHub-Release-style source
safely, and can the watch be updated over wireless ADB without data loss?

## Modules

- `core` (JVM, also used on the phone): the signed manifest, ECDSA P-256
  signatures, and `UpdateClient`, which checks the manifest signature before
  it trusts any field, then downloads the APK with resume (HTTP Range) and
  verifies its size and SHA-256.
- `tools` (JVM command `update-tools`): `keygen`, `publish` (writes a release
  folder: APK, `manifest.json`, `manifest.json.sig`), `serve` (serves release
  folders like GitHub: `/releases/download/<tag>/<asset>` redirects to an asset
  host with Range support, and can cut one download), `cert` (APK signing
  certificate, checked with apksig) and `fetch` (the host-side watch path).
- `data` (Android library): a notes database, the pre-update backup and the
  migration with recovery. The migration to schema 2 rebuilds the table
  without a transaction, so a failure in the middle damages the data and only
  the backup can restore it.
- `app`: the phone app `org.t1dy.prototype.update`. It verifies the manifest,
  downloads, checks that the APK signing certificate equals the installed one
  and the manifest's, backs up, and only then opens a `PackageInstaller`
  session with `USER_ACTION_REQUIRED`. The new version migrates on
  `MY_PACKAGE_REPLACED`.
- `wear`: the watch app `org.t1dy.prototype.update.wear`, with the same data
  module. The host verifies the release and installs it with `adb install -r`.

Faults are switched on with flag files in app storage (`arm` action):
`backup` makes the pre-update backup fail, `migration` makes the migration
fail after it dropped the old table. Each step logs to
`files/out/update.jsonl` in app storage. The data are synthetic notes; there is
no health data.

## Keys

`scripts/update-check.sh` creates the manifest key pair in `update/out/keys/`
(git-ignored) on its first run. The phone build reads the public key from
there; without it the app rejects every manifest (`NO_PUBLIC_KEY`). The
wrong-certificate checks sign a copy of the APK with a throwaway keystore in
the run's `out/` folder. The APKs themselves use the debug key.

## Commands

Run from the `prototypes/` folder, with `ANDROID_HOME` set.

- JVM tests (no device): `./gradlew :update:core:test :update:tools:test`;
  script test: `scripts/update-lib.test.sh`
- Recovery tests on one running emulator:
  `ANDROID_SERIAL=emulator-5554 ./gradlew :update:data:connectedDebugAndroidTest`
- Phone checks: `scripts/update-check.sh <serial> [out-dir]`. It builds version
  1 and 2, publishes the releases (valid, tampered, bad signature, other
  certificate, cut download), serves them on port 8080 through `adb reverse`,
  and runs each check. It reinstalls the app. The out-dir must be inside
  `update/out/` (git-ignored); the default is a new folder there. Results go to
  `<out-dir>/results.txt`, one `PASS` or `FAIL` line per check;
  `setup.txt` names the device, the commit and the dialogs seen.
- Watch checks: `scripts/update-watch.sh <watch-serial> [out-dir]`, on the
  Wear emulator (`scripts/emulator.sh t1dy-wear-34`) or a watch over wireless
  ADB.

## Known limits

- **Play Protect.** On the Play Store emulator image, Play Protect shows "App
  scan recommended" after the installer confirmation, for an app that it has
  not seen. In one run it came on both updates, in the next on the first one
  only. The script chooses "More details", then "Install
  without scanning", so no APK goes to Google. A user sees the same two extra
  steps.
- **Local HTTP.** The server is plain HTTP on 127.0.0.1 (a network security
  config allows only that host). A real GitHub Release uses HTTPS; the client
  refuses a redirect from HTTPS to HTTP.
- **No rollback.** Android does not downgrade an app without uninstalling it.
  After a failed migration the new version runs on the restored data of the
  old schema, and tries the migration again on its next start.
- **Confirmation tap.** The scripts tap the confirmation with `uiautomator`
  and `input tap`. The check is that the installer asked and that the app
  stayed on version 1 for 10 seconds without the tap.
