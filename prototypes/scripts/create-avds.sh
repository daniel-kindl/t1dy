#!/usr/bin/env bash
# Creates the emulators of the prototypes, if they do not exist:
# a phone at the R-055 minimum (API 34), a phone at a current API (37) and a
# Wear OS 5 watch (API 34). The system images must be installed (see README).
set -euo pipefail

avdmanager="${ANDROID_HOME:?set ANDROID_HOME}/cmdline-tools/latest/bin/avdmanager"

create() {
  local name="$1" image="$2" device="$3"
  if grep -qx "$name" <<<"$("$avdmanager" list avd -c)"; then
    echo "exists: $name"
    return
  fi
  echo no | "$avdmanager" create avd --name "$name" --package "$image" --device "$device" >/dev/null
  echo "created: $name"
}

create t1dy-phone-34 "system-images;android-34;google_apis_playstore;x86_64" pixel_9a
create t1dy-phone-37 "system-images;android-37.0;google_apis_playstore;x86_64" pixel_9a
create t1dy-wear-34 "system-images;android-34;android-wear;x86_64" wearos_large_round
