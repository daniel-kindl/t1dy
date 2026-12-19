#!/usr/bin/env bash
# P4 phone checks against a local server that serves assets like a GitHub Release.
# Usage: scripts/update-check.sh <serial> [out-dir]   (run from prototypes/, ANDROID_HOME set)
# The device reaches the server through `adb reverse` on 127.0.0.1:8080. The script reinstalls
# org.t1dy.prototype.update, so its data on the device is lost. Results: <out-dir>/results.txt.
set -euo pipefail

serial=${1:?usage: $0 <serial> [out-dir]}
out=${2:-update/out/phone-$(date +%Y%m%d-%H%M%S)}
export ANDROID_SERIAL=$serial
pkg=org.t1dy.prototype.update
port=8080
# shellcheck source-path=SCRIPTDIR source=update-lib.sh
source "$(dirname "$0")/update-lib.sh"
mkdir -p "$out/apks"
: >"$out/results.txt"

keys
for version in 1 2; do
  ./gradlew -q :update:app:assembleDebug -Pupdate.version="$version"
  cp update/app/build/outputs/apk/debug/app-debug.apk "$out/apks/update-$version.apk"
done
other_signed "$out/apks/update-2.apk" "$out/apks/update-2-other.apk"

releases="$out/releases"
publish() { # publish <tag> <apk>
  "$tools" publish --root "$releases" --tag "$1" --apk "$2" --key update/out/keys/private.b64 \
    --package "$pkg" --version-code 2 --version-name 0.0.2 >/dev/null
}
publish v2 "$out/apks/update-2.apk"
publish v2-cut "$out/apks/update-2.apk"
publish v2-tampered "$out/apks/update-2.apk"
flip_byte "$releases/v2-tampered/update-2.apk"
publish v2-badsig "$out/apks/update-2.apk"
sed -i 's/"versionName":"0.0.2"/"versionName":"0.0.9"/' "$releases/v2-badsig/manifest.json"
publish v2-othercert "$out/apks/update-2-other.apk"
cut=$(($(stat -c %s "$out/apks/update-2.apk") / 3))

"$tools" serve --root "$releases" --port "$port" --cut "v2-cut/update-2.apk:$cut" >"$out/server.log" 2>&1 &
server=$!
trap 'kill $server 2>/dev/null || true' EXIT
sleep 2
adb reverse tcp:$port tcp:$port >/dev/null

url() { echo "http://127.0.0.1:$port/t1dy/t1dy/releases/download/$1/manifest.json"; }
ctl() { adb shell am start -W -n "$pkg/.ControlActivity" "$@" >/dev/null; }
events() { adb exec-out run-as "$pkg" cat files/out/update.jsonl 2>/dev/null || true; }
since() { events | tail -n +"$(($1 + 1))"; }
mark() { events | wc -l; }
version() { grep -o 'versionCode=[0-9]*' <<<"$(adb shell dumpsys package "$pkg")" | head -1 | cut -d= -f2; }
fingerprint() { # the data line of the status event that answers this request, matched by its tag
  local tag
  tag="fp-$(date +%s%N)-$RANDOM"
  ctl --es action status --es tag "$tag"
  wait_event 0 "\"tag\":\"$tag\"" 15 || return 0
  grep "\"tag\":\"$tag\"" <<<"$(events)" | grep -o 'data [0-9]* rows sha256=[0-9a-f]*' || true
}
wait_event() { # wait_event <mark> <pattern> [seconds]
  local deadline=$((SECONDS + ${3:-60}))
  until grep -q "$2" <<<"$(since "$1")"; do
    ((SECONDS < deadline)) || return 1
    sleep 1
  done
}
log_has() { grep -q "$1" <<<"$(events)"; }
not_fetched() { ! grep -q "$1" "$out/server.log"; }
resumed() { log_has "\"bytesOnDisk\":\"$1\"" && log_has "\"resumedFrom\":\"$1\""; }
kept() { # kept <version> <before> <after> <outcome>: all 20 seeded rows, same content
  [[ $(version) == "$1" && $2 == "data 20 rows sha256="* && $2 == "$3" ]] && log_has "$4"
}
one_flow_since() { # exactly one installer session, and the overlapping request refused as busy
  [[ $(grep -c '"event":"session_created"' <<<"$(since "$1")") == 1 &&
    $(grep -c '"event":"busy"' <<<"$(since "$1")") == 1 ]]
}
no_session_since() { ! grep -q '"event":"session_created"' <<<"$(since "$1")"; }
fresh_v1() {
  adb uninstall "$pkg" >/dev/null 2>&1 || true
  adb install "$out/apks/update-1.apk" >/dev/null
  adb shell appops set "$pkg" REQUEST_INSTALL_PACKAGES allow
  ctl --es action seed --es count 20
}
# confirm_install <mark>: taps the system confirmation, and on a Play Protect "App scan recommended"
# dialog chooses "More details", then "Install without scanning" (the APK is not sent to Google).
# Fails unless the installer reports a result. Logs each dialog seen to $out/dialogs.txt.
confirm_install() {
  local deadline=$((SECONDS + 90)) ui node
  while ((SECONDS < deadline)); do
    grep -q '"event":"install_\(success\|failed\)"' <<<"$(since "$1")" && return 0
    adb shell uiautomator dump /sdcard/t1dy-ui.xml >/dev/null 2>&1 || true
    ui=$(adb exec-out cat /sdcard/t1dy-ui.xml 2>/dev/null | grep -o '<node [^>]*' || true)
    if node=$(grep -m1 'text="\(Update\|UPDATE\|Install\|INSTALL\)"[^>]*packageinstaller' <<<"$ui"); then
      echo "installer confirmation" >>"$out/dialogs.txt"
      tap_node "$node" center
    elif node=$(grep -m1 'Install without scanning' <<<"$ui"); then
      echo "play protect: install without scanning" >>"$out/dialogs.txt"
      tap_node "$node" last_line
    elif node=$(grep -m1 'text="More details"' <<<"$ui"); then
      echo "play protect: app scan recommended" >>"$out/dialogs.txt"
      tap_node "$node" center
    fi
    sleep 2
  done
  return 1
}
tap_node() { # tap_node <node> center|last_line
  local x1 y1 x2 y2
  read -r x1 y1 x2 y2 < <(grep -o 'bounds="[^"]*"' <<<"$1" | tr -c '0-9' ' ' | xargs)
  if [[ $2 == center ]]; then
    adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
  else
    adb shell input tap $(((x1 + x2) / 2)) $((y2 - 30))
  fi
}

# update_rejected <check> <tag> <reason>: the update stops with that reason, before any installer session.
update_rejected() {
  local m
  m=$(mark)
  ctl --es action update --es url "$(url "$2")"
  if wait_event "$m" '"event":"\(rejected\|backup_failed\)"' && grep -q "$3" <<<"$(since "$m")" &&
    no_session_since "$m" && grep -q '"sessions":"0"' <<<"$(since "$m")" && [[ $(version) == 1 ]]; then
    result PASS "$1" "$3, no installer session, still version 1"
  else
    result FAIL "$1" "$(since "$m" | tr '\n' ' ')"
  fi
}

fresh_v1
update_rejected tampered_package v2-tampered '"reason":"INTEGRITY"'
update_rejected bad_manifest_signature v2-badsig '"reason":"BAD_SIGNATURE"'
update_rejected wrong_apk_certificate v2-othercert '"reason":"WRONG_CERTIFICATE"'
check badsig_apk_not_fetched "no request for the package of a bad manifest" \
  not_fetched v2-badsig/update-2.apk
ctl --es action arm --es fault backup
update_rejected failed_backup_stops v2 '"event":"backup_failed"'
ctl --es action disarm

# Interrupted download, then resume, explicit confirmation and data kept.
before=$(fingerprint)
m=$(mark)
ctl --es action update --es url "$(url v2-cut)"
wait_event "$m" '"event":"interrupted"' || true
m2=$(mark)
# Two requests at once: the second must not start a second flow (it logs busy if it overlaps).
ctl --es action update --es url "$(url v2-cut)"
ctl --es action update --es url "$(url v2-cut)"
if wait_event "$m2" '"event":"user_action_requested"'; then
  sleep 3
  check one_flow_at_a_time "$(grep -c '"event":"busy"' <<<"$(since "$m2")" || true) busy (needs 1), $(grep -c '"event":"session_created"' <<<"$(since "$m2")" || true) installer session (needs 1)" \
    one_flow_since "$m2"
  check download_resumes "cut at $cut bytes, resumed from $cut" \
    resumed "$cut"
  sleep 10
  check install_needs_confirmation "user action requested; still version $(version) after 10 s without a tap" test "$(version)" = 1
  confirm_install "$m2" || result FAIL confirm_tap "no installer result after the confirmation"
  wait_event "$m2" '"event":"migration"' 60 || true
  after=$(fingerprint)
  check data_survives_update "version $(version); before: $before; after: $after" \
    kept 2 "$before" "$after" 'Migrated(from=1, to=2'
else
  result FAIL download_resumes "$(since "$m" | tr '\n' ' ')"
fi

# Failed migration restored from the pre-update backup.
fresh_v1
before=$(fingerprint)
ctl --es action arm --es fault migration
m=$(mark)
ctl --es action update --es url "$(url v2)"
if wait_event "$m" '"event":"user_action_requested"' && confirm_install "$m" && wait_event "$m" '"event":"migration"' 60; then
  after=$(fingerprint)
  check failed_migration_restored "before: $before; after: $after; $(since "$m" | grep -o 'Restored([^,]*, error=[^,]*' | head -1)" \
    kept 2 "$before" "$after" 'Restored(from=1'
else
  result FAIL failed_migration_restored "$(since "$m" | tr '\n' ' ')"
fi

events >"$out/update.jsonl"
adb reverse --remove tcp:$port >/dev/null || true
{
  echo "device: $(adb shell getprop ro.product.model | tr -d '\r'), Android $(adb shell getprop ro.build.version.release | tr -d '\r') (API $(adb shell getprop ro.build.version.sdk | tr -d '\r')), $(adb shell getprop ro.build.fingerprint | tr -d '\r')"
  echo "commit: $(git rev-parse HEAD)$(git diff --quiet HEAD -- . || echo ' (dirty)')"
  echo "dialogs: $(sort "$out/dialogs.txt" 2>/dev/null | uniq -c | tr -s ' ' | paste -sd ';')"
  echo "passed: $(grep -c '^PASS' "$out/results.txt"), failed: $(grep -c '^FAIL' "$out/results.txt" || true)"
} | tee "$out/setup.txt"
! grep -q '^FAIL' "$out/results.txt"
