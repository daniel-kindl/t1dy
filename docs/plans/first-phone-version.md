# Plan: First phone version

Issue: none
Specification: [SPEC.md](../../SPEC.md) v0.6, APPROVED (snapshot `fe40e6d`).
The owner approved this plan and the start of slice 1 on 2026-12-29. Each later
slice starts on the owner's OK.

## Goal

The owner opens T1Dy on the Galaxy A14 5G and sees the latest Dexcom Share
reading, its trend and its age, and never mistakes an old reading for a current
one. Then T1Dy keeps reading with the screen off, and only then does it alert.

## Acceptance criteria

These apply to the parts that this version has. The rest of each criterion stays
open for later versions.

| Criterion | Slice | Evidence |
| --- | --- | --- |
| AC-001 source interface, AC-042 adapters | 1 | contract tests with a Share fixture and a second test source |
| AC-030 reading, unit, trend and age first | 1 | UI tests, also with empty, missing-time and future-time data |
| AC-038 stale display and distinct failure states | 1, 2 | injected failures under virtual time |
| AC-051 mmol/L and mg/dL values and bands | 1 | unit tests at the band edges, UI test |
| AC-052 large text, TalkBack, contrast | each | UI tests on each new screen |
| AC-043 encrypted database | 1 | inspection of a copied database file |
| AC-041, AC-055 Android 14 and current | each | build, emulator with API 34, A14 with Android 15 |
| AC-004 gap recovery, without Clarity | 2 | fixture tests and the live 3-hour test of AC-069 |
| AC-005, AC-006 on the phone | 3 | virtual time tests and a real run on the A14 |
| AC-069 24 hours unplugged on the A14 | 3 | the recorded run, before any release |
| AC-040 cold start and battery on the A14 | 1, 3 | recorded measurements |
| AC-066 at least two visual directions | before 1 | the owner's choice |

## Out of scope

Watch, companion server, dashboard, analysis, reports, event logging, Clarity,
plugins, automations, widgets, Czech, in-app updates and release channels. The
app is installed over ADB. Nothing is published.

## Risks and open questions

- **The connection can hang with the screen off** ([P2](../evidence/prototypes/p2-background.md)).
  The cause is not known. Slice 2 tests retries on the A14 before anything is
  built on them. If they do not get through, the fetch design changes.
- **Share is unofficial.** It can change or stop. The source sits behind an
  interface, and a failure shows as a state, never as an old value.
- **The Share password is on the phone.** It is encrypted with an Android
  Keystore key and is never in a log, a backup or an export.
- **Alerts are supplemental.** The G7 app stays the primary safety system.
- **Critical changes** (freshness, alerts, credentials, data loss) need the
  owner's approval before merge (R-071).
- Open: none that blocks slice 1.

## Before slice 1: choose the look (done)

The owner approved [DESIGN.md](../../DESIGN.md) on 2026-12-29. The dot chart of the
last 3 hours moves from slice 4 into slice 1.

Mockups of the main screen in at least two directions, made with `dk-design`:
current, stale, no reading, and login failed. The owner chooses (R-066). No UI
code is written before that.

## Slices

### 1. Open the app and see the latest reading and its age

Depends on: the chosen look
Evidence first: failing tests for the freshness rules: current up to 10 minutes,
stale after that; a sample 5 minutes ahead is current with age 0, one 5 minutes
and 1 second ahead is quarantined; clock rollback; 181 mg/dL shows as 10.0 in the
181 to 250 band. These become the protected acceptance tests.
Work:
- The Gradle build of the product, separate from `prototypes/`, with ktlint,
  Android Lint, warnings as errors, and a CI job that builds and tests.
- Share login with the password in encrypted storage, and logout that deletes it.
- Read the latest readings when the app opens and every 5 minutes while it is
  open. One deadline covers the whole fetch, DNS included.
- Store readings in an encrypted Room database, so the last one shows offline.
- The main screen: value, unit, trend, age, and a distinct state for stale,
  offline, login failed, rate limited, Share error and no reading.
- ADRs for the source interface, storage and credentials.
Verification: tests on the emulator with API 34. On the A14: log in, compare the
value and time with the G7 app, switch on airplane mode and see the age grow and
the reading turn stale at 10 minutes. Measure the cold start against 2 seconds.
Needs OK: the merge (freshness and credentials are critical). The owner logs in to
Share on the A14.
Done when: the A14 shows the live reading with its age, and each failure state was
seen through an injected failure.

### 2. Readings keep arriving with the screen off, and gaps are filled

First a time-boxed test on the A14, about one night: does a fetch with a short
deadline and retries get through when the connection hangs? Then background
fetching after a reboot too, a recorded outcome for every attempt, gap recovery,
and a history that shows gaps.

### 3. T1Dy alerts for urgent low, low, high and signal loss

Repeats, acknowledge, snooze and the alarm in Do Not Disturb, then the 24-hour
unplugged run on the A14. A release is possible only after it passes.

### 4. See the last 24 hours as a chart with visible gaps

Current reading first, chart below it.
