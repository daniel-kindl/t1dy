# shellcheck shell=bash
# Shared helpers of the P4 update scripts. Source it after setting $out.
# shellcheck disable=SC2154 # $out is set by the sourcing script.
tools=update/tools/build/install/update-tools/bin/update-tools

# inside_out_root <dir> [root]: true when dir is under root (default update/out) and no part of
# either path is a symlink, so raw output and the throwaway keystore stay git-ignored.
inside_out_root() {
  local root=${2:-update/out} dir_real dir_plain root_real root_plain
  dir_real=$(realpath -m "$1") dir_plain=$(realpath -ms "$1")
  root_real=$(realpath -m "$root") root_plain=$(realpath -ms "$root")
  [[ $dir_real == "$dir_plain" && $root_real == "$root_plain" && $dir_plain == "$root_plain"/* ]]
}

if ! inside_out_root "$out"; then
  echo "out-dir must be inside update/out/, without symlinks: $out" >&2
  exit 2
fi

result() { # result PASS|FAIL <check> <detail>
  printf '%s\t%s\t%s\n' "$1" "$2" "$3" | tee -a "$out/results.txt"
}

check() { # check <name> <detail> <command...>: PASS when the command succeeds
  local name=$1 detail=$2
  shift 2
  if "$@"; then result PASS "$name" "$detail"; else result FAIL "$name" "$detail"; fi
}

keys() {
  # The private key must stay in the git-ignored update/out/, never behind a symlink.
  if ! inside_out_root update/out/keys; then
    echo "update/out/keys must be a real folder inside update/out/" >&2
    exit 2
  fi
  ./gradlew -q :update:tools:installDist
  [[ -f update/out/keys/private.b64 ]] || "$tools" keygen update/out/keys
}

# new_secret_file <path>: a new random password file, mode 600. It removes what is at the path first
# and creates the file exclusively, so it never writes through a symlink or into an old file.
new_secret_file() {
  rm -f "$1"
  (umask 077 && set -C && openssl rand -hex 16 >"$1")
}

# other_signed <in.apk> <out.apk>: the same APK, signed with a throwaway key instead of the debug key.
other_signed() {
  local build_tools="${ANDROID_HOME:?}/build-tools/37.0.0"
  if [[ ! -f "$out/other.jks" ]]; then
    new_secret_file "$out/other.pass"
    keytool -genkeypair -keystore "$out/other.jks" -storepass:file "$out/other.pass" -alias other \
      -keyalg RSA -keysize 2048 -validity 30 -dname CN=t1dy-other >/dev/null 2>&1
  fi
  "$build_tools/apksigner" sign --ks "$out/other.jks" --ks-pass "file:$out/other.pass" --out "$2" "$1"
}

flip_byte() { # flip_byte <file>: change one byte in the middle, as a tampered download would
  python3 -I - "$1" <<'PY'
import sys
path = sys.argv[1]
data = bytearray(open(path, "rb").read())
data[len(data) // 2] ^= 0xFF
open(path, "wb").write(data)
PY
}
