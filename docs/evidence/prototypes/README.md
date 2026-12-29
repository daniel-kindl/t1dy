# Prototype evidence records

This folder holds the evidence records of the R-069 prototypes (see the
[plan](../../plans/r-069-prototypes.md)). Each record answers one feasibility
question with a verdict: **proceed**, **revise** or **stop**. AC-069 needs four
reviewed records before a production design depends on them.

SPEC.md v0.6, a draft, proposes to change that: a check that failed or did not
run may move to the first slice that depends on it, except after a stop
verdict. Until the owner approves v0.6, the rule above applies. The criteria
below stay as they are for the prototype runs.

The criteria below were fixed before any prototype ran. A record applies them
as written. If a criterion turns out to be wrong, the record says so and
proposes a change; the change needs the owner's OK before it counts.

## Rules

- **No health data.** A record holds timing statistics, counts and
  percentages. It holds no glucose value, trend, Share credential or raw log
  line. Raw output stays in the git-ignored `prototypes/<name>/out/` folder.
- **Reproducible.** A record names the prototype commit, the device and OS
  version, the run dates and the command that produced each figure from the
  raw output.
- **Honest gaps.** Each check that did not run, and each difference between
  the emulator and a physical device, is listed under limitations. A check
  that did not run never counts as a pass.
- **One verdict.** Proceed: every proceed condition holds. Stop: any stop
  condition holds. Revise: anything else. A revise or stop verdict names the
  affected requirements and the proposed change.
- **Follow-up.** Each verdict becomes an ADR in `docs/adr/`. A changed value
  or design becomes a SPEC.md revision with a new review and the owner's
  approval (C-003).

## Record template

Copy this into `docs/evidence/prototypes/p<n>-<name>.md`.

```markdown
# P<n> <name>: evidence record

- Question: <the question from the criteria below>
- Verdict: PROCEED | REVISE | STOP
- Prototype commit: <sha>
- Devices: <device, OS version, build number; emulator image and API level>
- Run dates: <start and end, with time zone>
- Reproduce: <commands that build, run and summarize>
- Affected requirements: <IDs>
- Follow-up ADR: <docs/adr/NNNN-title.md, or pending>

## Method

## Measurements

| Criterion | Threshold | Measured | Met |
| --- | --- | --- | --- |

## Limitations

## Verdict reasoning
```

## Criteria

Two kinds of threshold appear below. **Spec values** come from SPEC.md: the
Q1 cadence of 5 minutes, stale display at 10 minutes and stale alert at
20 minutes; the Q3 battery budget of 3 % a day on the Galaxy A14 5G; the Q5
and AC-006 escalation timelines; R-002, R-010, R-028 and R-049. **Gates** are
set by this plan for the experiment, not by SPEC.md: the 95 % shares, the
2-minute and 1-minute windows, the 3-hour gap and the 20 cycles. A record
names which kind each threshold is.

Scope: the Galaxy A14 5G is the only physical device. Emulator results are
labeled as emulator results. Each Android version that R-055 supports and
that a run did not cover is listed under limitations.

### P1 Share recovery

Question: can T1Dy read and backfill Dexcom Share from Czechia, with what
delay, session lifetime and limits? Affects R-001, R-004, R-038, R-069, Q1.

Run: at least 72 hours, one latest-reading request every 5 minutes. One
3-hour pause ends at least 1 hour and at most 20 hours before the run ends.
After the pause, one gap request for the paused window. After the run, one
24-hour reference request that covers the whole pause. No other requests
(bounded load, see the [prototype rules](../../../prototypes/README.md)).

Measurements:

- **Reference set:** every sample returned by any request of the run,
  including the 24-hour reference requests, identified by sample time.
- **First-seen delay:** for each reference sample whose sample time falls in
  a live polling window (outside the 3-hour pause), the time of the first poll
  that returned it minus its sample time. The 5-minute poll interval adds up
  to 5 minutes. The record reports the count, the median, the 95th percentile
  and the maximum.
- **Recovered gap:** the samples that the gap request returns for the
  36 five-minute slots of the pause, against the samples that the 24-hour
  reference request returns for the same window. The reference request must
  succeed.
- **Unexplained gaps:** 5-minute slots with no reference sample, counted and
  listed. The probe cannot tell a sensor gap from an upload or Share gap, so
  the record does not attribute them (R-038).
- **Sessions:** each session start and renewal, and whether each renewal
  happened without manual action.
- **Errors:** each failed request by type, including any rate-limit
  response.

Proceed when all hold:

- Login and reads work from Czechia.
- At least 95 % of the live-window reference samples have a first-seen delay
  of at most 10 minutes (spec value: stale display).
- The gap request returns every sample that the reference request returns
  for the paused window, and together they fill at least 34 of its 36 slots
  (gate). Each empty slot is listed as an unexplained gap.
- At least one session renewal was observed, and every renewal happened
  without manual action. If no renewal happened during the run, renewal is
  untested and the verdict cannot be proceed.

Stop when any holds:

- Share cannot be read from Czechia.
- A session renewal needed manual action.

### P2 Android background

Question: can the phone fetch every 5 minutes, alert and escalate reliably
with the screen off for days? Affects R-005, R-006, R-038, R-040, R-055, Q1,
Q3, Q5.

Run: each strategy (WorkManager, foreground service, exact alarms) for at
least 72 hours on the Galaxy A14 5G with the screen off, including one
reboot without opening the app. The fake source may replace Share for the
schedule measurements.

Measurements, per strategy:

- **Slots:** every 5-minute slot from the start to the end of the run.
- **On-time share:** slots with an attempt that started within 2 minutes of
  the slot time, against all slots. A slot without an attempt is not on time.
- **Longest gap:** the longest of these: from the run start to the first
  successful fetch, between two successful fetches, and from the last
  successful fetch to the run end.
- **Battery:** the app's battery use from the system battery stats, as a
  percentage of full capacity per 24 hours, averaged over the run.
- **Reboot:** whether fetching resumed after the reboot without user action.
- **Platform evidence:** the Android version and build; whether the device
  entered Doze during the run; the foreground service type used and any
  timeout or stop that the system imposed; each permission the strategy needs
  (for example exact alarms) and whether the device granted it.

Alert checks, once, with the best strategy, in Do Not Disturb:

- A low alert is delivered.
- Urgent low, unacknowledged: alerts at 0 and 5 minutes, then an escalated
  alarm at 10 minutes that sounds in Do Not Disturb (spec value: AC-006).
- Stale, unacknowledged: alert at 20 minutes without a new reading, repeat at
  35, escalated alarm at 50 that sounds in Do Not Disturb (spec value:
  AC-006).
- Each permission that the escalation needs on this Android version (for
  example full-screen intents or notification policy access), and whether
  the owner can grant it.

Proceed when one strategy meets all of these and the alert checks pass:

- At least 95 % of slots are on time.
- The longest gap is at most 10 minutes (spec value: stale display).
- Battery use is at most 3 % a day (spec value: Q3).
- Fetching resumed after the reboot.

Stop when every strategy completed its 72-hour run, or is documented as
unavailable on Android 14 or later, and none kept its longest gap under
20 minutes (spec value: stale alert). A strategy that was not run cannot
support a stop verdict.

### P3 Watch sync

Question: can the phone deliver observations to the watch and receive queued
watch events once and in order, and can watch surfaces show the sample time?
Affects R-002, R-003, R-010, R-028, Q3, Q6.

Run: a paired phone emulator and Wear OS 5 emulator, 20 disconnect and
reconnect cycles. Each observation and each event has a stable ID (Q6).

Measurements:

- **Delivery:** observations sent against observations stored on the watch,
  by ID: each stored once, in sample-time order.
- **Queued events:** events created on the watch while disconnected,
  including across a watch restart and a second reconnect, against events
  stored on the phone by ID. The pending marker on the watch clears only after
  the phone confirms durable receipt.
- **Rendering latency:** while connected, the time from phone receipt of a
  new observation to its sample time being visible on the complication and on
  the tile, read from the rendered UI.
- **Offline age:** while disconnected, the age shown on the complication and
  the tile increases with the clock, and the sample time stays correct
  (R-002, R-010).
- **Refresh:** the refreshes triggered by each reconnect.
- **Install:** whether the watch app installs and updates over ADB.

Proceed when all hold:

- 100 % of observations are stored once and in order.
- 100 % of queued events are stored on the phone exactly once.
- The phone confirms every queued event. No pending marker clears before that
  confirmation, and every marker has cleared and stays cleared after the
  second reconnect (AC-028).
- The complication and the tile show the new sample time within 1 minute of
  phone receipt while connected.
- Offline age increases and the sample time stays correct on both surfaces.
- Each reconnect causes exactly one refresh.

Otherwise revise. This record shows feasibility on the emulator only. The
physical Galaxy Watch 7 and its Bluetooth link are a listed gap.

### P4 Update distribution

Question: can the phone install a signed update from a GitHub-Release-style
source safely, and can the watch be updated over wireless ADB without data
loss? Affects R-049, R-050, Q3.

Checks, on the Galaxy A14 5G and the emulator, against a local server that
serves assets like a GitHub Release. Each check names the device it ran on.

Phone:

- A tampered package is rejected before the installer starts.
- A manifest with a bad signature is rejected before the installer starts.
- An interrupted download resumes and completes.
- The install needs an explicit user confirmation.
- App data survives the update.
- A failed pre-update backup stops the update.
- A failed migration is restored from the pre-update backup.

Watch, on the Wear OS emulator (the physical watch is a listed gap):

- The APK signature is verified against the expected certificate before the
  ADB install, and a package with a wrong signature is refused.
- The watch app updates over ADB and keeps its data.
- A failed watch migration is restored.

Proceed when every check passes. Stop when Android offers no in-app install
path with explicit user confirmation for a sideloaded app. Otherwise revise.
