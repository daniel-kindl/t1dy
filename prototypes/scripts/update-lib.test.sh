#!/usr/bin/env bash
# Tests the output guard and the secret file of update-lib.sh without a device.
# Run from prototypes/: scripts/update-lib.test.sh
set -euo pipefail
out=update/out/lib-test
# shellcheck source-path=SCRIPTDIR source=update-lib.sh
source "$(dirname "$0")/update-lib.sh"

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp/root" "$tmp/visible"
ln -s "$tmp/visible" "$tmp/root/link"
ln -s "$tmp/visible" "$tmp/rootlink"
failures=0

expect() { # expect <0|1> <description> <command...>
  local want=$1 what=$2 got=1
  shift 2
  if "$@"; then got=0; fi
  if [[ $got != "$want" ]]; then
    echo "FAIL: $what: expected $want, got $got" >&2
    failures=$((failures + 1))
  fi
}

expect 0 "a folder under the root" inside_out_root "$tmp/root/run" "$tmp/root"
expect 1 "the root itself" inside_out_root "$tmp/root" "$tmp/root"
expect 1 "a folder outside the root" inside_out_root "$tmp/visible/run" "$tmp/root"
expect 1 "a path through ..  to outside" inside_out_root "$tmp/root/../visible/run" "$tmp/root"
expect 1 "a symlink under the root" inside_out_root "$tmp/root/link/run" "$tmp/root"
expect 1 "a root that is a symlink" inside_out_root "$tmp/rootlink/run" "$tmp/rootlink"
expect 1 "a keys folder that is a symlink" inside_out_root "$tmp/root/link" "$tmp/root"
expect 0 "the real keys folder" inside_out_root update/out/keys

echo keep >"$tmp/visible/target"
ln -s "$tmp/visible/target" "$tmp/root/secret"
new_secret_file "$tmp/root/secret"
expect 0 "the secret file is a regular file" test -f "$tmp/root/secret" -a ! -L "$tmp/root/secret"
expect 0 "the secret file has mode 600" test "$(stat -c %a "$tmp/root/secret")" = 600
expect 0 "the symlink target is untouched" test "$(cat "$tmp/visible/target")" = keep

if ((failures > 0)); then
  echo "$failures failed" >&2
  exit 1
fi
echo "PASS: update-lib"
