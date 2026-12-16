#!/usr/bin/env bash
# Builds the hello phone and Wear apps, installs each on a running device or
# emulator, launches it and checks that its activity is in front.
# Usage: scripts/smoke.sh <phone-serial> <wear-serial>
# Run from the prototypes/ folder. Fails on the first error.
set -euo pipefail

if [[ $# -ne 2 ]]; then
  echo "usage: $0 <phone-serial> <wear-serial>" >&2
  exit 2
fi
phone="$1"
wear="$2"
adb="${ANDROID_HOME:?set ANDROID_HOME}/platform-tools/adb"
# shellcheck source=prototypes/scripts/resumed.sh
source "$(dirname "$0")/resumed.sh"

./gradlew --no-daemon --quiet :hello-phone:assembleDebug :hello-wear:assembleDebug

check() {
  local serial="$1" apk="$2" component="$3"
  "$adb" -s "$serial" install -r -t "$apk" >/dev/null
  local result
  result="$("$adb" -s "$serial" shell am start -W -n "$component")"
  if ! grep -q "Status: ok" <<<"$result"; then
    echo "FAIL: $component did not start on $serial" >&2
    echo "$result" >&2
    exit 1
  fi
  # A freshly booted emulator can still bring its home screen to the front
  # after am start returns, so check up to 10 times, 1 s apart.
  local activities
  for _ in {1..10}; do
    activities="$("$adb" -s "$serial" shell dumpsys activity activities | tr -d '\r')"
    if is_resumed "$component" <<<"$activities"; then
      break
    fi
    sleep 1
  done
  if ! is_resumed "$component" <<<"$activities"; then
    echo "FAIL: $component is not the resumed activity on $serial" >&2
    grep ResumedActivity <<<"$activities" >&2 || true
    exit 1
  fi
  echo "ok: $component runs on $serial"
}

check "$phone" hello-phone/build/outputs/apk/debug/hello-phone-debug.apk org.t1dy.prototype.hello/.MainActivity
check "$wear" hello-wear/build/outputs/apk/debug/hello-wear-debug.apk org.t1dy.prototype.hello.wear/.MainActivity
