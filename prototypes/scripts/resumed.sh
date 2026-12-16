# shellcheck shell=bash
# Sourced by smoke.sh. Prints nothing; returns 0 when the dumpsys text on
# stdin shows exactly <component> as a resumed activity.
# Usage: is_resumed <package/.Activity> < dumpsys-output
is_resumed() {
  local component="$1" line
  while IFS= read -r line; do
    if [[ "$line" == *ResumedActivity* && " ${line} " == *" ${component} "* ]]; then
      return 0
    fi
  done
  return 1
}
