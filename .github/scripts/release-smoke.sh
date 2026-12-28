#!/usr/bin/env bash
# CI only. This temporary copy is signed with the runner's disposable debug key.
set -euo pipefail
[[ "$GITHUB_ACTIONS" == true && "$(adb -e shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
tools="$(find "$ANDROID_HOME/build-tools" -name apksigner | sort -V | tail -1)"
apk="$RUNNER_TEMP/finora-smoke.apk"
"$tools" sign --ks "$HOME/.android/debug.keystore" --ks-key-alias androiddebugkey \
    --ks-pass pass:android --key-pass pass:android --out "$apk" app/build/outputs/apk/release/app-release-unsigned.apk
"$tools" verify "$apk"
permissions="$("$(dirname "$tools")/aapt" dump permissions "$apk")"
if grep -q 'android.permission.INTERNET' <<< "$permissions"; then
    echo "Unexpected Internet permission in release"
    exit 1
fi

package=com.shawkikjoha.finora
adb -e install --no-incremental -r "$apk"
for mode in no yes; do
    adb -e shell cmd uimode night "$mode"
    adb -e shell am start -S -W -n "$package/.MainActivity"
    ready=false
    for attempt in {1..6}; do
        if adb -e shell uiautomator dump /dev/tty | grep -F 'Your finances' >/dev/null; then
            ready=true
            break
        fi
        sleep 1
    done
    if [[ "$ready" != true ]]; then
        adb -e logcat -d -b crash -t 60
        exit 1
    fi
    echo "Release smoke passed (night mode: $mode)"
done
