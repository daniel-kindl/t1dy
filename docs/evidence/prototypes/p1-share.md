# P1 Share recovery: evidence record

- Question: can T1Dy read and backfill Dexcom Share from Czechia, with what
  delay, session lifetime and limits?
- Verdict: REVISE. Reads, delay and session renewal meet the criteria. The gap
  test proved nothing, because Share had no samples during the pause.
- Prototype commit: `e24d197`
- Devices: tangolab (Linux home server), Java 27 running the JDK 21 build. No
  Android device.
- Run dates: 2026-12-16 17:02 to 2026-12-19 17:02, CET.
- Reproduce: the summary command in the
  [probe README](../../../prototypes/share-probe/README.md), on the run's
  `out/events.jsonl`.
- Affected requirements: R-001, R-004, R-038, R-069, Q1.
- Follow-up ADR: pending.

## Method

One latest-reading request every 5 minutes for 72 hours, with a 3-hour pause
from 03:02 to 06:02 on 19 December. One gap request followed the pause, and one
24-hour reference request ended the run.

## Measurements

| Criterion | Threshold | Measured | Met |
| --- | --- | --- | --- |
| Login and reads from Czechia | work | worked | yes |
| First-seen delay at most 10 minutes (spec value) | at least 95 % | 99.9 % of 742 samples; median 4.9, p95 5.0, maximum 9.9 minutes; 1 sample never seen by a poll | yes |
| Gap request returns every reference sample | all | no reference sample existed in the pause | not shown |
| Pause slots filled (gate) | at least 34 of 36 | 0 of 36 | no |
| Session renewals without manual action | all, at least 1 | 3 of 3 | yes |

Failed requests: 3, all `SessionNotValid`, each followed by an automatic
renewal. The first two sessions lasted about 24 hours, the third about 13. No
rate-limit response was seen.

Unexplained gaps: 122 five-minute slots. 110 of them are one block, from
23:17 on 18 December to about 08:27 on 19 December, which covers the whole pause. The
other 12 are spread over 17 and 18 December.

## Limitations

- **Backfill after a gap is untested.** Before the run, a live smoke test on
  16 December returned 287 samples for 24 hours. That shows that Share serves
  history, not that T1Dy recovers a gap.
- The probe cannot tell why Share had no samples overnight: the sensor, the G7
  app or the upload.
- One account, one network and one 72-hour period.
- The probe ran on a server, not on a phone.

## Verdict reasoning

The filled-slots gate failed, so the verdict cannot be proceed. No stop
condition holds: Share is readable from Czechia and every renewal was automatic.
The delay supports the Q1 stale threshold of 10 minutes. The proposed change is
to R-069: the gap recovery check moves to the first slice that reads Share,
instead of a second 72-hour run.
