# Plan: R-069 feasibility prototypes

Issue: none
Specification: [SPEC.md](../../SPEC.md) v0.5, APPROVED (snapshot `5b822dd`).
This plan does not authorize implementation. Each increment starts only on the
owner's instruction.

## Change of 2026-12-29

The owner decided to skip the long reruns and to prove the open points in the
first slices. The details below are a proposal. They take effect when the owner
approves SPEC.md v0.6, which changes R-069:

- P1 and P2 end with the records [P1](../evidence/prototypes/p1-share.md) and
  [P2](../evidence/prototypes/p2-background.md), both REVISE. No 72-hour run
  is repeated or added.
- The gap recovery check of P1, and the background, battery and alert checks of
  P2 on the A14, move to the first phone slice. It is not released until they
  pass. The other two P2 strategies run only if `ALARM_CLOCK` fails there.
- Increment 5 (P3) waits until the watch slice is next, and the A14 checks of
  increment 6 (P4) until the in-app update slice is next.
- Increment 7 reviews each record before the first slice that depends on it,
  not all four at once.

The increments below keep their original text.

## Goal

Answer four feasibility questions with disposable prototypes before any
production design depends on them (R-069, section 7 of SPEC.md):

1. **Share recovery:** can T1Dy read and backfill Dexcom Share from Czechia,
   with what delay, session lifetime and limits?
2. **Android background:** can the phone fetch every 5 minutes, alert and
   escalate reliably with the screen off for days?
3. **Watch sync:** can the phone deliver observations and receive queued
   watch actions through the Wear Data Layer once and in order, and can watch
   surfaces show the sample time?
4. **Update distribution:** can the phone install a signed update from a
   GitHub-Release-style source safely, and the watch be updated over wireless
   ADB without data loss?

Each answer is an evidence record with a proceed, revise or stop verdict. The
verdicts also settle the provisional Q1 values and part of Q3.

## Acceptance criteria

- AC-069: four reproducible evidence records, each with observed limitations
  and a proceed, revise or stop verdict, reviewed before any affected design
  is committed.
- Each record names the exact prototype commit, device, OS version and run
  dates, and the command that reproduces it.
- No glucose value, Share credential or raw log is committed. Records hold
  timing statistics and counts only (owner decision, 2026-12-16).
- C-002: every prototype builds and its fake-source mode runs without a
  physical device. Each check that needed a physical device and could not run
  is listed as a gap.

## Out of scope

- Production code, architecture or UI. Prototype code is not reused: the
  production slices are rebuilt under R-068 with full quality gates.
- The companion server, dashboard, analysis and Health Connect.
- Publishing a release or pushing a release tag (hard limit).
- CI for the prototype builds. They build and test locally with the commands
  in their README files. Increment 0 adds CI for the repository checks only.

## Risks and open questions

- **Devices.** The owner has a Galaxy A14 5G and no Pixel 9a or Galaxy Watch
  7. All watch evidence therefore comes from the emulator, and the verdict of
  prototype 3 records the physical watch as an untested gap. Open: are the
  Pixel 9a and Watch 7 planned purchases, and should a physical rerun be a
  condition of the watch verdict?
- **A14 OS version.** R-055 needs Android 14 or later. If the A14 runs
  Android 13, it must be updated before increment 2 can use it.
- **Share is unofficial.** Dexcom documents no third-party Share contract (see
  the SPEC.md references). The endpoints, the regional host for Czechia and
  the backfill window used by community clients are unverified assumptions
  until prototype 1 observes them. Excessive requests could lock the owner's
  account: probes stay at one request per 5 minutes plus a bounded login and
  backfill test.
- **Share prerequisites.** Share must be on in the G7 app, with at least one
  follower, for Share to receive data. The owner confirms this before
  increment 3.
- **Credentials.** The Share login is a secret. It is passed at run time
  (secret prompt, or an environment file outside the repository on tangolab),
  never written to the repository, a log or a record.
- **Foreground service limits.** Android 14 needs a declared foreground service
  type, and Android 15 limits some types (for example `dataSync`) to 6 hours a
  day. Which type, if any, T1Dy may use is a question for prototype 2.
- **Alarm escalation.** Q5 needs an alarm that bypasses Do Not Disturb. The
  permissions for full-screen intents, exact alarms and notification policy
  access on Android 14+ are tested in prototype 2.
- **Physical-only behavior.** Samsung battery management, the real watch
  Bluetooth link and complication update throttling differ between devices and
  emulator. Each record lists such differences as limitations.

## Increments

### 0. Repository foundation

Depends on: none
Evidence first: unit tests of the Markdown link checker fail before the
checker exists. Each CI check is shown to fail on a seeded bad input: a broken
link, a broken workflow, a fake token in a commit, and a SPEC.md with a broken
requirement ID.
Work:
- `.gitignore` for prototype raw output (`prototypes/*/out/`), local secret
  files, and Gradle, Android, editor, Node.js and Go output.
- `.mise.toml`: JDK 21 (Temurin) for the Gradle builds and Node.js 26 for the
  repository scripts.
- `scripts/check-links.mjs` and its tests: each relative link in the tracked
  Markdown files resolves.
- `.github/workflows/validate.yml`, job `validate`, on each pull request and
  each push to `main`: the script tests, the link check, the dk-spec structure
  check of SPEC.md (fixed to one dkstack commit by SHA-256), actionlint with
  shellcheck, and a gitleaks scan of the whole history. Tool binaries are
  fixed by version and SHA-256.
- AGENTS.md Project facts: the local commands of these checks.
Verification: each check passes on the branch, locally and in CI, and fails
on its seeded bad input.
Needs OK: none for the files. Making `validate` a required check of `main`
needs a ruleset, which the owner deferred on 2026-12-16.
Done when: the pull request is merged and `validate` passes on `main`.

### 1. Evidence frame and verdict criteria

Depends on: 0
Evidence first: this increment is the oracle. It fixes the questions,
measurements and verdict thresholds before any prototype runs.
Work:
- `docs/evidence/prototypes/README.md`: record template with the fields
  question, setup (commit, device, OS, build, dates), method and reproduce
  command, measurements, limitations, verdict, affected requirements and
  follow-up ADR.
- Verdict criteria per prototype, derived from SPEC.md:
  - P1 Share: **proceed** if login works from Czechia, at least 95 % of
    5-minute samples are first seen within 10 minutes of their sample time
    (the Q1 stale threshold), and backfill returns every sample of a gap of at
    least 3 hours; **revise** Q1 if the delay or backfill window is worse;
    **stop** if Share cannot be read from Czechia or sessions cannot be
    renewed without manual action.
  - P2 background: **proceed** if a strategy achieves at least 95 % of fetch
    attempts within 2 minutes of schedule and no gap over 10 minutes over
    72 hours screen-off, and uses at most 3 % battery a day on the A14 (Q3);
    the escalated alarm sounds in Do Not Disturb; **revise** otherwise;
    **stop** if no strategy keeps a gap under 20 minutes (the stale alert).
  - P3 watch sync: **proceed** if 100 % of observations arrive once and in
    order across 20 disconnect cycles, queued watch events arrive exactly
    once, the complication shows the sample time within one minute of phone
    receipt while connected, and a reconnect causes one refresh; **revise**
    otherwise.
  - P4 update: **proceed** if a tampered package and a bad manifest signature
    are rejected before install, an interrupted download resumes, the update
    needs an explicit user confirmation and keeps data, a failed migration is
    restored, and a wireless ADB watch update keeps data; **stop** if Android
    allows no confirmed in-app install path.
- `prototypes/README.md`: prototypes are disposable, have no product
  dependants, write raw output only to the git-ignored `prototypes/*/out/`,
  and are frozen after their verdict.
- `.gitignore` for `prototypes/*/out/` and local secret files.
Verification: independent review (Codex or Gemini) of the criteria against
SPEC.md R-001, R-002, R-005, R-006, R-010, R-028, R-040, R-049, R-055, Q1,
Q3, Q5.
Needs OK: none (docs change).
Done when: the template, criteria and rules are on `main` and reviewed.

### 2. Android build and emulator capability

Depends on: 1
Evidence first: a `hello` phone app and Wear app build from a clean checkout
and launch on the emulator; the command fails if the build fails.
Work:
- Install the Android emulator and system images: phone API 34 (R-055
  minimum), a current phone API, and Wear OS 5. Owner gave the OK on
  2026-12-16.
- A Gradle (Kotlin DSL) project under `prototypes/` with a version-pinned
  wrapper and JDK 21 from mise; a phone module and a Wear module.
- Pair the phone and Wear emulators.
- Check the A14 OS version and connect it with wireless ADB.
- Record the build, launch and pairing commands in `prototypes/README.md`
  and in AGENTS.md Project facts.
Verification: clean clone, run the documented commands, both apps launch on
the paired emulators; `adb devices` lists the A14.
Needs OK: OS update of the A14 if it runs Android 13.
Done when: the documented commands build and launch both apps on emulators,
and the A14 connects.
Note (2026-12-16): the A14 runs Android 15, so no OS update is needed. The PC
has 16 GB of RAM, so only one emulator runs at a time and the A14 is the phone
for watch pairing. The pairing itself needs the owner's Google account on the
A14 and moves to increment 5. Wireless ADB to the A14 works (checked
2026-12-16, `adb devices` lists it over USB and Wi-Fi).

### 3. P1 Share probe

Depends on: 1. Runs in parallel with 2 (JVM only, separate folder).
Evidence first: unit tests against synthetic Share responses (login,
latest, backfill, expired session, error, rate limit) fail before the client
exists.
Work:
- `prototypes/share-probe/`: a Kotlin JVM command-line probe with a small
  Share client and a fake mode.
- Live smoke test from this PC: login, latest reading, backfill of the last
  24 hours. Credentials from a secret prompt.
- 72-hour run on tangolab: poll every 5 minutes, log first-seen time against
  sample time, session renewals and errors to `out/`; one controlled gap test
  (pause 3 hours, then backfill).
- A summary command that turns `out/` into the aggregate statistics for the
  record.
Verification: tests pass; the summary reproduces the record figures from the
run's `out/` data.
Needs OK: deploy and run the probe as a container or service on tangolab
(owner chose tangolab on 2026-12-16; confirm the exact deploy before it
starts). Owner confirms Share and a follower are on.
Done when: record P1 has measurements, limitations and a verdict.
Note (2026-12-16): the owner OK'd the deploy as a systemd user unit of the
user `agent` on tangolab (JDK 21 from mise, login files mode 600, deleted
after the run, no restart after an authentication stop). The owner has no
Share follower. The live smoke test passed without one on 2026-12-16 from
this PC (OUS host): login ok, latest reading 177 s old, 24-hour backfill 287
samples. So Share works from Czechia without a follower.
The 72-hour run started on tangolab on 2026-12-16 at 17:02 CET (probe at
`e24d197`, unit `t1dy-share-probe.service` of the user `agent`, Java 27 from
mise runs the JDK 21 build). Pause Sat 19 Dec 03:02 to 06:02 CET, end Sat 19
Dec 17:02 CET, before the Sunday upgrade reboot.

### 4. P2 Android background behavior

Depends on: 2; the real-source phase also depends on 3.
Evidence first: an instrumented test on the emulator asserts that each
scheduled attempt is logged with its planned and actual time, using a fake
source and accelerated schedule.
Work:
- `prototypes/background/`: one app with three switchable strategies:
  WorkManager, a foreground service with a 5-minute loop (type chosen and
  justified), and exact alarms. Each attempt is logged; fake source first,
  then the P1 Share client.
- 72 hours per strategy on the A14 with the screen off, through Doze and one
  reboot. Battery use from the system battery stats.
- Notification test: a low alert and a critical alert with escalation per Q5,
  in Do Not Disturb, with the required permissions on Android 14+.
- Emulator run of the same with fake source, to separate OS from Samsung
  behavior.
Verification: tests pass; the summary reproduces the record figures.
Needs OK: none beyond the device runs.
Done when: record P2 has per-strategy measurements, limitations and a
verdict.
Note (2026-12-16): owner answers. The A14 is a spare phone: it may run
unplugged, idle and unused for each 72-hour run. The schedule runs use the
fake source now (an HTTP GET to a content-free endpoint, so the fetch crosses
the network); the Share client is added after the P1 run ends on 19 December,
so the Share account never has two pollers. The alert check may run at any
time. Facts found: the A14 has no screen lock; the foreground service uses
type `specialUse` (Android 15 caps `dataSync` at 6 hours a day and bars it
from `BOOT_COMPLETED`); WorkManager periodic work has a 15-minute floor, so
the WorkManager strategy chains one-time requests. Order of the runs:
`ALARM_CLOCK`, `FOREGROUND_SERVICE`, `WORK_MANAGER`, without a battery
optimization exemption (Android default); a strategy that fails is rerun
with the exemption only if the owner asks. The Share phase is one 72-hour
run of the best strategy, not three.
The `ALARM_CLOCK` run started on 2026-12-16 at 20:37 CET (prototype at
`e83bd30`, slot 0 at 20:42:35, A14 unplugged at 20:37:52 at 80 %, no
battery optimization exemption). Reboot by `adb reboot` over Wi-Fi from the
development PC on Fri 18 Dec 08:45 (user timer `t1dy-p2-reboot`). Earliest
collection: Sat 19 Dec 20:43 CET.

### 5. P3 Watch sync

Depends on: 2. Runs in parallel with 4 and 6 (separate folder, emulators).
Evidence first: an instrumented test on the paired emulators sends 100
numbered observations with a disconnect in the middle and asserts exactly-once
in-order delivery; it fails before the sync code exists.
Work:
- `prototypes/watch-sync/`: phone to watch observation delivery and watch to
  phone event queue over the Data Layer, with an ID per event; a complication
  and a tile that show value and sample time.
- 20 disconnect and reconnect cycles; measure delivery latency, duplicates,
  refreshes per reconnect, and complication update delay and throttling.
- Install and update the Wear app over ADB on the emulator (the Q3 path).
Verification: tests pass; the summary reproduces the record figures.
Needs OK: none.
Done when: record P3 has measurements, limitations, the physical-watch gap
and a verdict.
Note (2026-12-16): the owner chose to start increment 5 only after all P2
runs end (about 26 December). P3 pairs the Wear emulator with the A14, which
must stay unplugged and unused during each P2 run, and two emulators at once
exceed the 16 GB of the development PC.

### 6. P4 Update distribution

Depends on: 2. Device runs follow 4 on the A14; emulator runs can start in
parallel.
Evidence first: tests that a tampered APK and a manifest with a bad signature
are rejected before the installer starts, using generated fixtures.
Work:
- `prototypes/update/`: a signed manifest (key generated locally, never
  committed) listing version, size and SHA-256; a local HTTP server that
  serves the manifest and APK like a GitHub Release asset (redirect and range
  requests); in-app download with resume, verification, and a
  `PackageInstaller` session that needs user confirmation.
- Update tests: interrupted download, tampered package, bad signature, a
  pre-update backup, and a migration that fails and is restored.
- Watch: update the Wear app over ADB and check that its data survives.
Verification: tests pass; each AC-049 case is observed on the A14 and the
emulator.
Needs OK: any test against a real GitHub Release, draft or published (hard
limit on releases). The plan avoids it by default.
Done when: record P4 has measurements, limitations and a verdict.
Note (2026-12-19): the prototype is in `prototypes/update/`. The emulator
checks pass on the phone (API 34) and Wear OS 5 emulators, recorded in
[the P4 record](../evidence/prototypes/p4-update.md) with the verdict pending.
The A14 checks follow the P2 runs. Play Protect adds an "App scan recommended"
step to a sideloaded update.

### 7. Verdict review and follow-up

Depends on: 3, 4, 5, 6.
Evidence first: the four records exist with verdicts.
Work:
- Independent review of all four records by Codex and Gemini against the
  criteria of increment 1.
- For each verdict: an ADR in `docs/adr/` (proceed, revise or stop), and the
  Q1 values (P1, P2) and Q3 battery budget (P2) confirmed or changed.
- A changed value or design becomes a SPEC.md revision, which needs a new
  review and the owner's approval (C-003).
Verification: reviewers agree that each verdict follows from the measurements
and criteria.
Needs OK: owner approval of any SPEC.md revision; the owner's go-ahead for the
first production slice.
Done when: AC-069 is met: four reviewed records, ADRs written, and the spec
updated or confirmed.
