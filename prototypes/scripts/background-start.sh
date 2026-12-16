#!/usr/bin/env bash
# Starts one P2 strategy run on a phone connected over USB: installs the
# background prototype, grants its permissions, records the setup, resets the
# battery stats and starts the run. Unplug the phone before slot 0 (the delay)
# and leave it unplugged, idle and with the screen off until the collect step.
# Usage: scripts/background-start.sh <serial> <strategy> <run-dir> [delay-seconds] [source]
#   strategy: WORK_MANAGER | FOREGROUND_SERVICE | ALARM_CLOCK
#   source: http (default, a content-free endpoint) | local
# Run from the prototypes/ folder.
set -euo pipefail

if [[ $# -lt 3 || $# -gt 5 ]]; then
  echo "usage: $0 <serial> <strategy> <run-dir> [delay-seconds] [source]" >&2
  exit 2
fi
serial="$1"
strategy="$2"
run_dir="$3"
delay="${4:-300}"
source="${5:-http}"
adb="${ANDROID_HOME:?set ANDROID_HOME}/platform-tools/adb"
package="org.t1dy.prototype.background"
apk="background/app/build/outputs/apk/debug/app-debug.apk"

if [[ -e "$run_dir" ]]; then
  echo "$run_dir exists; use a new run folder" >&2
  exit 1
fi
mkdir -p "$run_dir"

./gradlew --no-daemon --quiet :background:app:assembleDebug
"$adb" -s "$serial" install -r "$apk" >/dev/null
"$adb" -s "$serial" shell pm grant "$package" android.permission.POST_NOTIFICATIONS
"$adb" -s "$serial" shell appops set "$package" SCHEDULE_EXACT_ALARM allow
# AppOps writes to disk later; flush now so that the grant survives the reboot.
"$adb" -s "$serial" shell appops write-settings >/dev/null
"$adb" -s "$serial" shell run-as "$package" rm -f files/out/attempts.jsonl

{
  echo "date: $(date --iso-8601=seconds)"
  echo "commit: $(git rev-parse HEAD)$(git diff --quiet HEAD -- . || echo ' (dirty)')"
  echo "strategy: $strategy, source: $source, delay: ${delay}s"
  echo "model: $("$adb" -s "$serial" shell getprop ro.product.model)"
  echo "android: $("$adb" -s "$serial" shell getprop ro.build.version.release)"
  echo "build: $("$adb" -s "$serial" shell getprop ro.build.display.id)"
  echo "uid: $(grep -m1 -o 'appId=[0-9]*' <<<"$("$adb" -s "$serial" shell dumpsys package "$package")")"
  echo "lock screen disabled: $("$adb" -s "$serial" shell locksettings get-disabled)"
  echo "battery optimization exemption: $(grep -c "$package" <<<"$("$adb" -s "$serial" shell dumpsys deviceidle whitelist)" || true)"
  echo "standby bucket: $("$adb" -s "$serial" shell am get-standby-bucket "$package")"
  echo "run any in background: $("$adb" -s "$serial" shell cmd appops get "$package" RUN_ANY_IN_BACKGROUND)"
} | tr -d '\r' >"$run_dir/setup.txt"

"$adb" -s "$serial" shell dumpsys batterystats --reset >/dev/null
"$adb" -s "$serial" shell am start -W -n "$package/.ControlActivity" \
  --es action start --es strategy "$strategy" --es delay "$delay" --es source "$source" >/dev/null
"$adb" -s "$serial" shell input keyevent HOME
"$adb" -s "$serial" shell input keyevent SLEEP
cat "$run_dir/setup.txt"
echo "started; unplug the phone within ${delay}s"
