# P2 Android background: evidence record

- Question: can the phone fetch every 5 minutes, alert and escalate reliably
  with the screen off for days?
- Verdict: REVISE. One of three strategies ran, its run is not valid for
  battery use or Doze, and about a quarter of its fetches failed.
- Prototype commit: `e83bd30`
- Devices: Galaxy A14 5G (SM-A146P), Android 15,
  `AP3A.240905.015.A2.A146PXXULEZJ3`, no battery optimization exemption.
- Run dates: 2026-12-16 20:37 to 2026-12-29 23:10, CET. Strategy: `ALARM_CLOCK`.
- Reproduce: from `prototypes/`, `scripts/background-collect.sh` pulls the log
  (see the [prototype README](../../../prototypes/background/README.md)), then
  `scripts/background-full-log.py background/out/p2-alarm-clock/attempts.jsonl`.
- Affected requirements: R-005, R-006, R-038, R-040, R-069, Q1, Q3, Q5.
- Follow-up ADR: pending.

## Method

An alarm clock alarm every 5 minutes starts a broadcast receiver, which makes
one HTTPS request to a content-free endpoint. Each request has a 20-second
connect timeout and a 20-second read timeout, and no limit on the whole fetch.

The figures cover the whole log, plugged-in time included. The
`background-summary` tool ends a run at the plug-in, so it sees only the first
0.58 hours: 7 attempts, all successful. Its battery figure for that period
(31 % a day) is not used: the period is too short.

## Measurements

| Criterion | Threshold | Measured | Met |
| --- | --- | --- | --- |
| Slots on time (gate) | at least 95 % | 100 % of 3,774 | yes, on power |
| Longest gap between successful fetches (spec value) | at most 10 minutes | 420 minutes | no |
| Battery use (spec value) | at most 3 % a day | not measured | not shown |
| Fetching resumed after the reboot | yes | yes, 0.7 minutes after boot | yes |
| Alert and escalation checks | pass | NOT RUN on the A14 | not shown |
| `FOREGROUND_SERVICE` and `WORK_MANAGER` runs | 72 hours each | NOT RUN | not shown |

930 of the 3,774 fetches had no success: 929 logged no result and 1 failed on
DNS. All 929 happened with the screen off, in 48 stretches. With the screen on,
none of the 2,084 fetches was lost.

## Why the results are missing

- **Known:** Android killed the app. The exit records name a broadcast ANR
  about 60 seconds after the alarm, and the saved stack traces show the fetch
  thread blocked in a socket connect. The two timeouts do not limit the whole
  fetch: each address of a host gets its own connect timeout, and the DNS lookup
  has none. The process died before it could log a result.
- **Not known:** why the connection hung. Android reported a validated network
  each time. The system log shows no Doze and no app freezer action. A sleeping
  Wi-Fi link is a possible cause, not a proven one. A one-minute screen-off test on
  29 December did not reproduce it: 6 of 6 fetches worked.

## Limitations

- **On power.** The phone was plugged in from the eighth slot, about 35 minutes
  after the first. The run says nothing about battery use or Doze.
- The fetches used a test endpoint, not Share.
- One phone and one Wi-Fi network. No mobile data.

## Verdict reasoning

The longest gap fails the criterion, so this is not proceed. The stop condition
needs a completed run of every strategy, so it does not hold either.

Inputs for the production design:

- One deadline for the whole fetch, DNS included, well below 60 seconds.
- Every attempt ends with a recorded outcome, also when the process dies.
- A failed attempt is retried before the next 5-minute slot.
- The scheduler sits behind an interface, so the strategy can change.

These limit the damage of a hung connection. They do not show that a retry gets
through while the connection hangs, so the check on the A14 must show it. The
proposed change is to R-069: that check moves to the first slice that fetches in
the background, instead of up to four 72-hour prototype runs.
