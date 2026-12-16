# P2 background prototype

Answers P2 of the [evidence criteria](../../docs/evidence/prototypes/README.md#p2-android-background):
can the phone fetch every 5 minutes, alert and escalate reliably with the
screen off for days? One Android app, `org.t1dy.prototype.background`, with
three switchable strategies, and a JVM summary command.

## Strategies

- `WORK_MANAGER`: one one-time WorkManager request per slot, chained.
  Periodic work has a 15-minute floor, so it cannot give a 5-minute cadence.
- `FOREGROUND_SERVICE`: a foreground service of type `specialUse` keeps the
  process in the foreground state; an exact `setExactAndAllowWhileIdle` alarm
  wakes it for each slot. `dataSync` is not used: Android 15 caps it at 6
  hours a day and does not let it start from `BOOT_COMPLETED`.
- `ALARM_CLOCK`: `AlarmManager.setAlarmClock` for each slot, without a
  foreground service. The status bar shows the alarm icon.

The alarm strategies need the exact-alarm permission (`SCHEDULE_EXACT_ALARM`,
Settings, Alarms and reminders). Without it they log `exact_alarm_denied` and
stop. After a reboot, `BootReceiver` resumes the run without opening the app.

Slot n is planned at start + n × 5 minutes. Each attempt logs its slot, the
planned and actual time and the device state (deep and light idle, screen,
battery level, charger, boot count, validated network), schedules the next
slot, then fetches. A wake of an earlier run, or of a slot already attempted,
is ignored. The log is `files/out/attempts.jsonl` in app storage, synced per
record. It holds no glucose value.

## Source

- `http` (default): a GET to `https://www.gstatic.com/generate_204`, a
  content-free endpoint. The fetch crosses the network, so Doze network
  limits count, as they would for Share.
- `local`: no network; for tests.

The Share source follows after the P1 run ends (plan, increment 4).

## Commands

Run from the `prototypes/` folder, with `ANDROID_HOME` set.

- Build: `./gradlew :background:app:assembleDebug`
- Summary tests (JVM): `./gradlew :background:core:test`
- Strategy tests, on one running emulator (`scripts/emulator.sh t1dy-phone-34`):
  `ANDROID_SERIAL=emulator-5554 ./gradlew :background:app:connectedDebugAndroidTest`.
  Each strategy runs four 15-second slots with the local source.
- Control from adb (the activity is `singleTop`, so a repeated start reaches it):

  ```bash
  adb shell am start -n org.t1dy.prototype.background/.ControlActivity \
    --es action start --es strategy ALARM_CLOCK [--es interval 300] [--es delay 60] [--es source http]
  adb shell am start -n org.t1dy.prototype.background/.ControlActivity --es action stop
  adb shell am start -n org.t1dy.prototype.background/.ControlActivity   # status and permissions
  ```

## A 72-hour run on the A14

1. Charge the phone and connect it over USB.
2. `scripts/background-start.sh R92W60RZV4B ALARM_CLOCK background/out/<run>`:
   installs, grants notifications and exact alarms (flushed with
   `appops write-settings`, else the grant is lost at the reboot), records
   the setup in `setup.txt`, resets the battery stats and starts the run
   with slot 0 after 5 minutes.
3. Unplug the phone before slot 0. Leave it unplugged, idle, screen off.
   Nothing stays connected: USB charges the phone, which stops Doze and
   spoils the battery figures.
4. Reboot once in the run, without opening the app.
5. After at least 72 hours, plug it in and run at once
   `scripts/background-collect.sh R92W60RZV4B background/out/<run>`. It stops
   the run, dumps the battery stats, pulls the logs and writes `summary.txt`.
   The plug-in can release a deferred attempt before the stop record; the
   summary ends the run when the first plugged attempt after the last
   unplugged one ran (the plug-in). Slots that the phone deferred until then
   still count as missing, and the plugged attempt is not counted.

Summary by hand: `./gradlew :background:core:installDist`, then
`background/core/build/install/background-summary/bin/background-summary <run>/attempts.jsonl --battery <run>/batterystats.txt --uid u0aNNN`
(NNN is the app ID minus 10000, from `setup.txt`).

## Alert check

Run once, with the best strategy, with Do Not Disturb on
(`adb shell cmd notification set_dnd priority`):

```bash
adb shell am start -n org.t1dy.prototype.background/.ControlActivity --es action alert --es scenario urgent_low
adb shell am start -n org.t1dy.prototype.background/.ControlActivity --es action ack
```

Scenarios: `low` (one alert), `urgent_low` (0, 5, 10 minutes) and `stale`
(20, 35, 50 minutes); the last step of the two critical scenarios is the
escalated alarm: an insistent notification on a channel with the alarm sound
(`USAGE_ALARM`), `setBypassDnd`, and a full-screen intent. `--es minute <ms>`
shortens a minute for a dry run. Each step logs its delay and the Do Not
Disturb state to `files/out/alerts.jsonl`; summary:
`background-summary alerts <run>/alerts.jsonl`. Capture `adb shell dumpsys audio`
and `adb shell dumpsys notification` at the escalated step as proof that it
sounded and was not intercepted.

## Known limits

- Every logged strategy failure (`exact_alarm_denied`, a refused foreground
  service start or promotion, a service timeout) keeps a run from meeting
  the proceed thresholds: the summary lists it as a reason.
- The emulator check (2026-12-16, API 34): on priority Do Not Disturb the
  escalated step played as `USAGE_ALARM` and was not intercepted, without
  notification policy access, so the channel did not get `bypassDnd`.
- The reboot drops the slots while the phone is down; the summary counts them
  as missing.
