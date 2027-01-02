#!/usr/bin/env bash
# CI only. This temporary copy is signed with the runner's disposable debug key.
set -euo pipefail
[[ "$GITHUB_ACTIONS" == true && "$(adb -e shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
tools="$(find "$ANDROID_HOME/build-tools" -name apksigner | sort -V | tail -1)"
apk="$RUNNER_TEMP/finora-smoke.apk"
"$tools" sign --ks "$HOME/.android/debug.keystore" --ks-key-alias androiddebugkey \
    --ks-pass pass:android --key-pass pass:android --out "$apk" app/build/outputs/apk/release/app-release-unsigned.apk
expectedCert="$(keytool -exportcert -keystore "$HOME/.android/debug.keystore" -alias androiddebugkey \
    -storepass android | sha256sum | cut -d' ' -f1)"
BUILD_TOOLS="$(dirname "$tools")" bash scripts/verify-candidate.sh "$apk" "$expectedCert"
permissions="$("$(dirname "$tools")/aapt" dump permissions "$apk")"
if grep -q 'android.permission.INTERNET' <<< "$permissions"; then
    echo "Unexpected Internet permission in release"
    exit 1
fi

package=com.shawkikjoha.finora
expected="${1:-}"
metadata="$("$(dirname "$tools")/aapt" dump badging "$apk")"
grep -Fq "package: name='$package' versionCode='${2:-7}' versionName='1.0.0'" <<< "$metadata"
# Run only on the disposable API 35 emulator. Restore its network for other CI steps.
offline="$(adb -e shell settings get global airplane_mode_on | tr -d '\r')"
if [[ "$offline" == 0 ]]; then
    trap 'adb -e shell cmd connectivity airplane-mode disable' EXIT
    adb -e shell cmd connectivity airplane-mode enable
fi
[[ "$(adb -e shell settings get global airplane_mode_on | tr -d '\r')" == 1 ]]
echo "Verified v1.0.0 metadata and airplane mode"
if [[ -z "$expected" ]]; then
    adb -e logcat -d -s FinoraProfile:I
    find app/build/outputs -name "finora-profile-*.txt" -exec cat {} +
fi

adb -e install --no-incremental -r "$apk"
matches_screen() {
    if [[ "$expected" == locked ]]; then
        grep -Fq 'Finora is locked' "$1" && ! grep -Eq 'Your finances|1,135.01' "$1"
    else
        grep -Fq 'Your finances' "$1" && { [[ -z "$expected" ]] || grep -Fq "$expected" "$1"; }
    fi
}
screen=/data/local/tmp/finora-home.xml
adb -e shell wm dismiss-keyguard
for mode in no yes; do
    adb -e shell cmd uimode night "$mode"
    adb -e shell am start -S -W -n "$package/.MainActivity"
    ready=false
    for attempt in {1..6}; do
        adb -e shell rm -f "$screen"
        if adb -e shell uiautomator dump "$screen" &&
            adb -e exec-out cat "$screen" > "$RUNNER_TEMP/home.xml" &&
            grep -Fq "package=\"$package\"" "$RUNNER_TEMP/home.xml" &&
            matches_screen "$RUNNER_TEMP/home.xml"; then
            ready=true
            break
        fi
        sleep 1
    done
    if [[ "$ready" != true ]]; then
        echo "Expected launch screen did not appear"
        adb -e shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' || true
        grep -oE 'text="[^"]+"' "$RUNNER_TEMP/home.xml" | head -25 || true
        adb -e logcat -d -b crash -t 60
        exit 1
    fi
    if [[ -n "$expected" ]]; then echo "Optimized upgrade screen verified: $expected"; fi
    echo "Release smoke passed (night mode: $mode)"
done

# Recreate the activity inside the same process after the clean-install smoke run.
# -W reports first display, not the time at which all dashboard data is ready.
if [[ -z "$expected" ]]; then
    before="$(adb -e shell pidof "$package" | tr -d '\r')"
    echo "FinoraProfile optimized activity recreation"
    adb -e shell am start -W -f 0x10008000 -n "$package/.MainActivity"
    after="$(adb -e shell pidof "$package" | tr -d '\r')"
    [[ -n "$before" && "$before" == "$after" ]]
    adb -e shell uiautomator dump "$screen"
    adb -e exec-out cat "$screen" > "$RUNNER_TEMP/warm.xml"
    grep -Fq 'Your finances' "$RUNNER_TEMP/warm.xml"
    echo "Same-process Home verified"
fi
