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

seed() {
    adb -e install --no-incremental -t .baseline/app/build/outputs/apk/debug/app-debug.apk
    adb -e install --no-incremental -t .baseline/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
    probe seed
    adb -e shell am force-stop "$package"
}
cleanup() {
    adb -e uninstall "$package.test"
    adb -e uninstall "$package"
}

seed
adb -e install --no-incremental -t -r app/build/outputs/apk/debug/app-debug.apk
probe upgrade
adb -e shell am force-stop "$package"
probe reopen
cleanup

# Exercise the optimized build directly over a second v0.2.0 install.
if [[ "$(adb -e shell getprop ro.build.version.sdk | tr -d '\r')" == 35 ]]; then
    seed
    bash .github/scripts/release-smoke.sh '৳48,099.50'
    cleanup
    adb -e shell cmd uimode night no
fi
