# shellcheck shell=bash
# Shared helpers of the P4 update scripts. Source it after setting $out.
# shellcheck disable=SC2154 # $out is set by the sourcing script.
tools=update/tools/build/install/update-tools/bin/update-tools

# Raw output, the throwaway keystore and its password must stay in the git-ignored update/out/.
case "$(realpath -m "$out")" in
  "$(realpath -m update/out)"/*) ;;
  *)
    echo "out-dir must be inside update/out/: $out" >&2
    exit 2
    ;;
esac

result() { # result PASS|FAIL <check> <detail>
  printf '%s\t%s\t%s\n' "$1" "$2" "$3" | tee -a "$out/results.txt"
}

check() { # check <name> <detail> <command...>: PASS when the command succeeds
  local name=$1 detail=$2
  shift 2
  if "$@"; then result PASS "$name" "$detail"; else result FAIL "$name" "$detail"; fi
}

keys() {
  ./gradlew -q :update:tools:installDist
  [[ -f update/out/keys/private.b64 ]] || "$tools" keygen update/out/keys
}

# other_signed <in.apk> <out.apk>: the same APK, signed with a throwaway key instead of the debug key.
other_signed() {
  local build_tools="${ANDROID_HOME:?}/build-tools/37.0.0"
  if [[ ! -f "$out/other.jks" ]]; then
    OTHER_PASS=$(openssl rand -hex 16)
    printf '%s' "$OTHER_PASS" >"$out/other.pass"
    chmod 600 "$out/other.pass"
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
