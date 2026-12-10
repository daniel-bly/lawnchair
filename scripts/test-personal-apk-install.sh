#!/usr/bin/env bash
set -euo pipefail

test_log=$(mktemp)
report() {
  local result=$?
  cat "$test_log"
  if [[ -n "${GITHUB_STEP_SUMMARY:-}" ]]; then
    {
      echo '### Android install result'
      echo '```text'
      cat "$test_log"
      echo '```'
    } >> "$GITHUB_STEP_SUMMARY"
  fi
  rm -f "$test_log"
  exit "$result"
}
trap report EXIT

{
  echo 'Official Lawnchair'
  adb install --no-incremental official.apk
  adb shell pm path app.lawnchair | grep '^package:'
  echo 'Lawnchair Personal'
  adb install --no-incremental personal-apk/*.apk
  adb shell pm path app.lawnchair.personal.debug | grep '^package:'
  echo 'Both launchers installed'
  adb shell pm list packages app.lawnchair
} > "$test_log" 2>&1
