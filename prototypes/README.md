# Prototypes

Disposable prototypes for the feasibility questions of R-069. The
[plan](../docs/plans/r-069-prototypes.md) lists them, and the
[evidence records](../docs/evidence/prototypes/README.md) give their criteria
and verdicts.

## Rules

- **Disposable.** Prototype code is not product code. No product module
  depends on it, and the production slices are rebuilt under R-068 with the
  full quality gates.
- **Raw output stays local.** A prototype writes raw output, which can hold
  glucose readings, only to its git-ignored `out/` folder. Only aggregate
  statistics go into an evidence record.
- **No secrets.** Credentials and signing keys come from a secret prompt or
  a local file that `.gitignore` excludes. They never reach the repository, a
  log or a record.
- **Bounded Share load.** A live Share probe sends one latest-reading request
  every 5 minutes, plus only the gap and reference requests of its criteria.
  It never retries in a tight loop, so the owner's account is not locked.
- **Share prerequisite.** Share must be on in the G7 app before a live run.
  A follower is not needed: the smoke test passed without one (2026-12-16).
- **Runs without a device.** Each prototype has a fake mode that builds and
  runs without a physical device or a Share account (C-002).
- **Frozen after the verdict.** When its record has a reviewed verdict, a
  prototype gets no new features. Only a fix needed to reproduce the record
  is allowed.
- **Own README.** Each prototype folder has a README with its build, run and
  summary commands.
- **Small on memory.** The development PC has 16 GB of RAM. Run at most one
  emulator at a time, started with `scripts/emulator.sh`, which refuses a
  second one. Use the Galaxy A14 5G as the phone wherever a phone is needed,
  so only the Wear emulator runs. Do not build while an emulator boots.

## Setup

One time, with `ANDROID_HOME` set to `~/Android/Sdk`:

```bash
sdkmanager --install "emulator" "system-images;android-34;google_apis_playstore;x86_64" \
  "system-images;android-37.0;google_apis_playstore;x86_64" "system-images;android-34;android-wear;x86_64"
scripts/create-avds.sh
```

`create-avds.sh` creates `t1dy-phone-34` (the R-055 minimum), `t1dy-phone-37`
(a current API) and `t1dy-wear-34` (Wear OS 5).

## Commands

Run from this folder. The tools come from `../.mise.toml` (JDK 21). The Gradle
version is pinned by the wrapper and its SHA-256.

- Build: `./gradlew :hello-phone:assembleDebug :hello-wear:assembleDebug`
- Start one emulator: `scripts/emulator.sh t1dy-wear-34` (it runs as
  `emulator-5554`). Stop it: `adb -s emulator-5554 emu kill`
- Smoke test: `scripts/smoke.sh <phone-serial> <wear-serial>`, for example
  `scripts/smoke.sh R92W60RZV4B emulator-5554` with the A14 over USB and the
  Wear emulator. It builds both apps, installs and launches each, and fails
  unless each activity is in front.
- Script tests (no device): `scripts/resumed.test.sh`, `scripts/update-lib.test.sh`
- Share probe (P1): a standalone JVM build in [share-probe/](share-probe/README.md).
- Background (P2): [background/](background/README.md), run with
  `scripts/background-start.sh` and `scripts/background-collect.sh`.
- Update (P4): [update/](update/README.md), run with `scripts/update-check.sh`
  (phone) and `scripts/update-watch.sh` (watch).

## Devices

- Galaxy A14 5G (`SM-A146P`), Android 15 (API 35), serial `R92W60RZV4B`.
  USB works. Wireless ADB, after one USB connection (the mode resets on
  reboot):

  ```bash
  adb -s R92W60RZV4B tcpip 5555
  adb connect <a14-wifi-ip>:5555   # ip: adb shell ip -f inet addr show wlan0
  ```

  Then use `<a14-wifi-ip>:5555` as the phone serial.
  The A14 is a spare phone with no screen lock: `BOOT_COMPLETED` arrives
  without an unlock. The owner allows any use of it for the prototypes,
  including alarms in Do Not Disturb at any time (2026-12-16).
- Watch pairing: the Wear emulator pairs with the A14 through the Wear OS app
  on the A14, signed in with the owner's Google account. This is a one-time
  step that only the owner can do; increment 5 needs it.
