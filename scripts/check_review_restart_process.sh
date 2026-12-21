#!/usr/bin/env bash
# Requires a disposable emulator with network disabled and the debug-only reviewer fixture configured.
set -euo pipefail
app=fi.vladi.mynest
runner="$app.test/androidx.test.runner.AndroidJUnitRunner"
suite="$app.ReviewRestartProcessTest"
if [[ "${GITHUB_ACTIONS:-}" != true || "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" != 1 ]]; then
  echo "This fixture must run on this pull request’s disposable GitHub Actions emulator" >&2
  exit 2
fi
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon --stacktrace
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell pm clear "$app" | grep -Fx Success
phase() {
  local result
  result="$(adb shell am instrument -w -e class "$suite#$1" "$runner")"
  printf '%s\n' "$result"
  grep -Fq 'OK (1 test)' <<<"$result"
}
phase configureInFirstProcess
adb shell am force-stop "$app"
if [[ -n "$(adb shell pidof "$app" || true)" ]]; then
  echo "MyNest process was still alive after force-stop" >&2
  exit 1
fi
phase reopenAfterForceStop
