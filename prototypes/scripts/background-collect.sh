#!/usr/bin/env bash
# Ends a P2 strategy run right after the phone is plugged in again: stops the
# run, dumps the battery stats, pulls the logs and prints the summary.
# Usage: scripts/background-collect.sh <serial> <run-dir>
# Run from the prototypes/ folder.
set -euo pipefail

if [[ $# -ne 2 ]]; then
  echo "usage: $0 <serial> <run-dir>" >&2
  exit 2
fi
serial="$1"
run_dir="$2"
adb="${ANDROID_HOME:?set ANDROID_HOME}/platform-tools/adb"
package="org.t1dy.prototype.background"

# The stop record ends the run; the battery stats follow at once, before the
# charger can change them.
"$adb" -s "$serial" shell am start -W -n "$package/.ControlActivity" --es action stop >/dev/null
"$adb" -s "$serial" shell dumpsys batterystats >"$run_dir/batterystats.txt"
"$adb" -s "$serial" exec-out run-as "$package" cat files/out/attempts.jsonl >"$run_dir/attempts.jsonl"
# exec-out mixes stderr into the output, so pull the alert log only when it exists.
if "$adb" -s "$serial" shell run-as "$package" test -f files/out/alerts.jsonl; then
  "$adb" -s "$serial" exec-out run-as "$package" cat files/out/alerts.jsonl >"$run_dir/alerts.jsonl"
fi
"$adb" -s "$serial" shell dumpsys deviceidle >"$run_dir/deviceidle.txt"

uid_number="$(grep -o 'appId=[0-9]*' "$run_dir/setup.txt" | cut -d= -f2)"
uid="u0a$((uid_number - 10000))"
./gradlew --no-daemon --quiet :background:core:installDist
background/core/build/install/background-summary/bin/background-summary \
  "$run_dir/attempts.jsonl" --battery "$run_dir/batterystats.txt" --uid "$uid" | tee "$run_dir/summary.txt"
