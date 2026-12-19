#!/usr/bin/env bash
# P4 watch checks: the host verifies the release (manifest signature, SHA-256, APK signing
# certificate) before an ADB install, as the watch is updated over wireless ADB (SPEC.md Q3).
# Usage: scripts/update-watch.sh <watch-serial> [out-dir]   (run from prototypes/, ANDROID_HOME set)
# Reinstalls org.t1dy.prototype.update.wear, so its data on the watch is lost.
set -euo pipefail

serial=${1:?usage: $0 <watch-serial> [out-dir]}
out=${2:-update/out/watch-$(date +%Y%m%d-%H%M%S)}
export ANDROID_SERIAL=$serial
pkg=org.t1dy.prototype.update.wear
port=8081
# shellcheck source-path=SCRIPTDIR source=update-lib.sh
source "$(dirname "$0")/update-lib.sh"
mkdir -p "$out/apks"
: >"$out/results.txt"

keys
for version in 1 2; do
  ./gradlew -q :update:wear:assembleDebug -Pupdate.version="$version"
  cp update/wear/build/outputs/apk/debug/wear-debug.apk "$out/apks/watch-$version.apk"
done
other_signed "$out/apks/watch-2.apk" "$out/apks/watch-2-other.apk"
# The certificate the installed watch app is signed with; a production build pins it.
expected=$("$tools" cert "$out/apks/watch-1.apk")

releases="$out/releases"
publish() { # publish <tag> <apk>
  "$tools" publish --root "$releases" --tag "$1" --apk "$2" --key update/out/keys/private.b64 \
    --package "$pkg" --version-code 2 --version-name 0.0.2 >/dev/null
}
publish w2 "$out/apks/watch-2.apk"
publish w2-other "$out/apks/watch-2-other.apk"
"$tools" serve --root "$releases" --port "$port" >"$out/server.log" 2>&1 &
server=$!
trap 'kill $server 2>/dev/null || true' EXIT
sleep 2

url() { echo "http://127.0.0.1:$port/t1dy/t1dy/releases/download/$1/manifest.json"; }
ctl() { adb shell am start -W -n "$pkg/.ControlActivity" "$@" >/dev/null; }
events() { adb exec-out run-as "$pkg" cat files/out/update.jsonl 2>/dev/null || true; }
log_has() { grep -q "$1" <<<"$(events)"; }
since() { events | tail -n +"$(($1 + 1))"; }
mark() { events | wc -l; }
wait_event() { # wait_event <mark> <pattern> [seconds]
  local deadline=$((SECONDS + ${3:-60}))
  until grep -q "$2" <<<"$(since "$1")"; do
    ((SECONDS < deadline)) || return 1
    sleep 1
  done
}
version() { grep -o 'versionCode=[0-9]*' <<<"$(adb shell dumpsys package "$pkg")" | head -1 | cut -d= -f2; }
fingerprint() { # the data line of the status event that answers this request, matched by its tag
  local tag
  tag="fp-$(date +%s%N)-$RANDOM"
  ctl --es action status --es tag "$tag"
  wait_event 0 "\"tag\":\"$tag\"" 15 || return 0
  grep "\"tag\":\"$tag\"" <<<"$(events)" | grep -o 'data [0-9]* rows sha256=[0-9a-f]*' || true
}
fresh_v1() {
  adb uninstall "$pkg" >/dev/null 2>&1 || true
  adb install "$out/apks/watch-1.apk" >/dev/null
  ctl --es action seed --es count 20
}
# host_update <tag>: pre-update backup on the watch, then verify on the host, then ADB install.
host_update() {
  ctl --es action backup
  log_has '"event":"backup_ok"' || { echo "backup failed" >&2; return 1; }
  local verified apk
  verified=$("$tools" fetch --manifest "$(url "$1")" --key update/out/keys/public.b64 --package "$pkg" \
    --installed "$(version)" --dir "$out/download-$1" --cert "$expected" 2>>"$out/fetch.log") || return 1
  echo "$verified" >>"$out/fetch.log"
  # Install exactly the file that fetch verified, never another file in the folder.
  apk=$(sed -n 's/^verified \(.*\.apk\) version .*/\1/p' <<<"$verified")
  [[ -f $apk ]] || return 1
  echo "$1" >>"$out/installs.log"
  adb install -r "$apk" >/dev/null
}
kept() { # kept <before> <after> <outcome>: version 2, all 20 seeded rows, same content
  [[ $(version) == 2 && $1 == "data 20 rows sha256="* && $1 == "$2" ]] && log_has "$3"
}
refused_before_install() { # the host refused the certificate and never ran adb install
  grep -q '^rejected: certificate ' <<<"$(tail -1 "$out/fetch.log")" &&
    ! grep -qx w2-other "$out/installs.log" 2>/dev/null && [[ $(version) == 1 ]]
}

fresh_v1
if host_update w2-other; then
  result FAIL watch_wrong_signature_refused "installed: version $(version)"
else
  check watch_wrong_signature_refused "$(tail -1 "$out/fetch.log" | cut -c1-120); no adb install; still version $(version)" \
    refused_before_install
fi

fresh_v1
before=$(fingerprint)
if host_update w2; then
  after=$(fingerprint)
  check watch_update_keeps_data "before: $before; after: $after" kept "$before" "$after" 'Migrated(from=1, to=2'
else
  result FAIL watch_update_keeps_data "$(tail -1 "$out/fetch.log")"
fi

fresh_v1
before=$(fingerprint)
ctl --es action arm --es fault migration
if host_update w2; then
  after=$(fingerprint)
  check watch_failed_migration_restored "before: $before; after: $after" kept "$before" "$after" 'Restored(from=1'
else
  result FAIL watch_failed_migration_restored "$(tail -1 "$out/fetch.log")"
fi

events >"$out/update.jsonl"
{
  echo "device: $(adb shell getprop ro.product.model | tr -d '\r'), Android $(adb shell getprop ro.build.version.release | tr -d '\r') (API $(adb shell getprop ro.build.version.sdk | tr -d '\r')), $(adb shell getprop ro.build.fingerprint | tr -d '\r')"
  echo "commit: $(git rev-parse HEAD)$(git diff --quiet HEAD -- . || echo ' (dirty)')"
  echo "passed: $(grep -c '^PASS' "$out/results.txt"), failed: $(grep -c '^FAIL' "$out/results.txt" || true)"
} | tee "$out/setup.txt"
! grep -q '^FAIL' "$out/results.txt"
