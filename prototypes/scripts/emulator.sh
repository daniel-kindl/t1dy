#!/usr/bin/env bash
# Starts one emulator without a window, with at most 2 GB of RAM, and waits
# until it has booted. Refuses to start when another emulator runs, because
# the development PC has 16 GB of RAM.
# Usage: scripts/emulator.sh <avd-name>   Stop it with: adb -s emulator-5554 emu kill
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "usage: $0 <avd-name>" >&2
  exit 2
fi
sdk="${ANDROID_HOME:?set ANDROID_HOME}"
adb="$sdk/platform-tools/adb"

if pgrep -f "qemu-system" >/dev/null; then
  echo "an emulator already runs; stop it first (adb -s <serial> emu kill)" >&2
  exit 1
fi

log="${TMPDIR:-/tmp}/t1dy-emulator-$1.log"
nohup "$sdk/emulator/emulator" -avd "$1" -no-window -no-audio -no-boot-anim \
  -no-snapshot -memory 2048 -cores 2 -port 5554 >"$log" 2>&1 &

timeout 600 "$adb" -s emulator-5554 wait-for-device
for _ in $(seq 1 200); do
  if [[ "$("$adb" -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == "1" ]]; then
    echo "booted: $1 as emulator-5554"
    exit 0
  fi
  sleep 3
done
echo "boot timed out; log: $log" >&2
exit 1
