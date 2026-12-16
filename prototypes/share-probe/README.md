# Share probe (P1)

A command-line probe that answers P1 of the
[evidence criteria](../../docs/evidence/prototypes/README.md): can T1Dy read
and backfill Dexcom Share from Czechia, with what delay, session lifetime
and limits. Disposable, see the [prototype rules](../README.md).

It is a standalone JVM build (Kotlin, JDK 21), so it runs without the Android
SDK. It shares the Gradle wrapper and the version catalog of `prototypes/`.

## Commands

Run from `prototypes/`:

- Test: `./gradlew -p share-probe test`
- Build: `./gradlew -p share-probe installDist`, which writes
  `share-probe/build/install/share-probe/bin/share-probe`. Below, `probe`
  stands for that path.
- Fake mode (C-002), no account or network: `probe fake --out share-probe/out/fake`.
  It runs the whole 72-hour plan against a synthetic server in a few seconds
  and prints the summary.
- Live smoke test: `probe smoke --username-file FILE --password-file FILE`.
  Logs in, reads the latest reading and backfills 24 hours. Prints only
  counts and ages.
- Live run: `probe run --out DIR --username-file FILE --password-file FILE`.
  Options: `--hours 72`, `--pause-after-hours 58` (the pause then ends 11
  hours before the end), `--region ous|us` (default `ous`, which serves
  Czechia), `--owner-fixed` (see Stops).
- Summary: `probe summary DIR`. Prints the aggregate figures and the verdict
  of the P1 rules.

Each credential file holds one value. Make them with the secret prompt, keep
them outside the repository and delete them after the run. The probe never
prints or logs them.

The account is the owner's own Dexcom (publisher) login, not a follower's.
The pydexcom README says Share needs at least one follower. The owner's
account, without a follower, passed the smoke test on 2026-12-16 (login,
latest reading, 24-hour backfill), so the probe does not require one.

## What it sends

The Share API is unofficial. The endpoints, the application ID, the hosts,
the limits and the error codes come from the
[pydexcom](https://github.com/gagebenne/pydexcom) client (commit `3447aa0`).

- Login: `General/AuthenticatePublisherAccount` gives the account ID, then
  `General/LoginPublisherAccountById` gives the session ID. A renewal repeats
  only the second step.
- Reads: `Publisher/ReadPublisherLatestGlucoseValues` with `minutes` (at most
  1440) and `maxCount` (at most 288).
- Poll: every 5 minutes from the run start, `minutes=60`, `maxCount=12`. The
  first poll that returns a sample defines its first-seen time.
- Pause: 3 hours, no request.
- Gap request: once, at the end of the pause, for the pause plus 10 minutes.
- Reference request: once, at the end of the run, `minutes=1440`,
  `maxCount=288`.

The probe retries nothing. A failed poll waits for the next slot. A failed
gap or reference request is logged and not repeated, so the record then has
no gap result. After an expired session it logs in again once and repeats
that one read. A login that fails on the network is tried again at the next
slot.

Each request is logged as an attempt before it is sent. A slot more than 2
minutes late, for example after the host slept, is skipped, not caught up. A
restart never reuses a slot that already sent a request and never repeats the
gap or the reference request, even one that a crash cut off. The reference
request is sent only while its 24-hour window still covers the whole pause.

## Stops

A wrong password (`AccountPasswordInvalid`) or the attempt limit
(`SSO_AuthenticateMaxAttemptsExceeded`) stops the probe with exit code 3, so
the account is not locked. After such a stop the probe refuses to start
until the owner fixes the cause and starts it with `--owner-fixed`. The
probe logs that confirmation before any request, and the summary counts it
as a manual renewal, which the P1 rules treat as stop. An account error code
wins over an HTTP 429 status, so a lockout is never retried as a rate
limit.

## Output

`DIR/events.jsonl`, one JSON event a line, appended and flushed per event:
the run plan, each start, each attempt, each session start, restart or
renewal, each request with its window and sample times or its failure (kind,
HTTP status, Share error code), skipped requests, the owner's confirmation,
stops and the end. Unknown Share error codes are logged as `other`, since
they could echo a login or an ID. Times are epoch milliseconds, UTC.
It holds no glucose value, credential, account ID or session ID. A restart
with the same `DIR` resumes the plan from the log.

The folder `out/` is git-ignored. Only the summary figures go into the
record.

## Known limits

- The probe cannot tell a sensor gap from an upload or Share gap.
  Unexplained gaps are listed, not attributed.
- The sample just before the pause is first seen after it, so its delay
  includes the pause.
- A reference request counts only when its window covers the pause and
  Share did not cut the answer at `maxCount` before it.
- No documented rate-limit response exists. HTTP 429 counts as a rate limit;
  any other error is logged with its status and code.
