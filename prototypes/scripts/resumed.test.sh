#!/usr/bin/env bash
# Tests is_resumed without a device. Run: scripts/resumed.test.sh
set -euo pipefail
# shellcheck source=prototypes/scripts/resumed.sh
source "$(dirname "$0")/resumed.sh"

phone="org.t1dy.prototype.hello/.MainActivity"
wear="org.t1dy.prototype.hello.wear/.MainActivity"
failures=0

expect() {
  local want="$1" component="$2" text="$3" got=1
  if is_resumed "$component" <<<"$text"; then got=0; fi
  if [[ "$got" != "$want" ]]; then
    echo "FAIL: is_resumed $component expected $want, got $got" >&2
    failures=$((failures + 1))
  fi
}

expect 0 "$phone" "    topResumedActivity=ActivityRecord{59297261 u0 ${phone} t9}"
expect 1 "$phone" "    topResumedActivity=ActivityRecord{59297261 u0 ${wear} t9}"
expect 1 "$wear" "    topResumedActivity=ActivityRecord{59297261 u0 ${phone} t9}"
expect 1 "$phone" "    mLastPausedActivity: ActivityRecord{1 u0 ${phone} t9}"
expect 0 "$wear" "  mResumedActivity: ActivityRecord{abc u0 ${wear} t3}"

if [[ "$failures" -gt 0 ]]; then exit 1; fi
echo "PASS: is_resumed, 5 cases"
