#!/usr/bin/env bash
set -euo pipefail
[[ "$GITHUB_ACTIONS" == true && "$(adb -e shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
package=com.shawkikjoha.finora
# Only operate on a clean, disposable emulator before the regular test suite.
if adb -e shell pm list packages | tr -d '\r' | grep -Ex "package:com[.]shawkikjoha[.]finora([.]test)?"; then
    echo "Expected a clean CI emulator"
    exit 1
fi
probe() {
    local result
    result="$(adb -e shell am instrument -w -e class "$package.UpgradeProbe#$1" \
        "$package.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r')"
    printf '%s\n' "$result"
    grep -Fxq 'OK (1 test)' <<< "$result"
    echo "Upgrade phase passed: $1"
}

adb -e install --no-incremental .baseline/app/build/outputs/apk/debug/app-debug.apk
adb -e install --no-incremental .baseline/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
probe seed
adb -e shell am force-stop "$package"
adb -e install --no-incremental -r app/build/outputs/apk/debug/app-debug.apk
probe upgrade
adb -e shell am force-stop "$package"
probe reopen
# Leave a fresh emulator for the clean-install suite.
adb -e uninstall "$package.test"
adb -e uninstall "$package"
