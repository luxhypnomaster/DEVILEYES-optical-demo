#!/usr/bin/env bash
# PK-011 only. Run on a clean, authorized Android emulator with no existing app.
# Does not uninstall, clear data, change signature checks or disable system protections.
set -euo pipefail
[[ $# == 2 ]] || { echo "Usage: check_pk011_update.sh A-v9.apk B-v10.apk"; exit 2; }
package=io.github.devileyes.opticaldemo
[[ "${ANDROID_SERIAL:-}" == emulator-* ]] || { echo "Fresh isolated emulator required"; exit 2; }
if adb shell pm path "$package" | grep -q '^package:'; then
  echo "Existing app detected; refuse to touch its data"; exit 2
fi
echo "Device: $(adb shell getprop ro.build.version.release | tr -d '\r')"
adb install "$1"
version() {
  adb shell dumpsys package "$package" | tr -d '\r' | sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' | head -n 1
}
[[ "$(version)" == 9 ]]
marker="pk011-preserve-data-$(date +%s)-$$"
adb shell run-as "$package" mkdir -p files
printf '%s' "$marker" | adb shell "run-as $package sh -c 'cat > files/pk011-test-marker'"
uid_before="$(adb shell run-as "$package" id -u | tr -d '\r')"
[[ "$(adb shell run-as "$package" cat files/pk011-test-marker | tr -d '\r')" == "$marker" ]]
adb install -r "$2"
[[ "$(version)" == 10 ]]
uid_after="$(adb shell run-as "$package" id -u | tr -d '\r')"
[[ "$uid_before" == "$uid_after" ]]
[[ "$(adb shell run-as "$package" cat files/pk011-test-marker | tr -d '\r')" == "$marker" ]]
printf 'PASS: applicationId=%s versionCode=9->10 UID unchanged; private test file retained; no uninstall or clear.\n' "$package"
