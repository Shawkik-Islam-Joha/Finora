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
    result="$(adb -e shell am instrument -w -e baseline "$baseline" -e masked "$masked" -e class "$package.${2:-UpgradeProbe}#$1" \
        "$package.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r')"
    printf '%s\n' "$result"
    grep -Fxq 'OK (1 test)' <<< "$result"
    echo "Upgrade phase passed: $1"
}

seed() {
    adb -e install --no-incremental -t .baseline${baseline}/app/build/outputs/apk/debug/app-debug.apk
    adb -e install --no-incremental -t .baseline${baseline}/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
    if [[ "$baseline" == 5 ]]; then probe seed SchemaTenProbe; else probe seed; fi
    if [[ "$baseline" == 3 ]]; then probe configure PreferencesProbe; fi
    adb -e shell am force-stop "$package"
}
cleanup() {
    adb -e uninstall "$package.test"
    adb -e uninstall "$package"
}

# The optimized APK is not debuggable. After it has migrated the data, replace
# only the binary with the matching debug build to inspect the persisted rows.
verify_upgrade() {
    adb -e install --no-incremental -t -r app/build/outputs/apk/debug/app-debug.apk
    if [[ "$baseline" == 5 ]]; then probe upgrade SchemaTenProbe; else probe upgrade; fi
    adb -e shell am force-stop "$package"
    if [[ "$baseline" == 5 ]]; then probe reopen SchemaTenProbe; else probe reopen; fi
    if [[ "$baseline" == 3 ]]; then probe preserved PreferencesProbe; fi
}

restore_fixture() (
    if [[ "$api" == 35 ]]; then
        if [[ "$(adb -e shell settings get global airplane_mode_on | tr -d '\r')" == 0 ]]; then
            trap 'adb -e shell cmd connectivity airplane-mode disable' EXIT
            adb -e shell cmd connectivity airplane-mode enable
        fi
        [[ "$(adb -e shell settings get global airplane_mode_on | tr -d '\r')" == 1 ]]
        echo "Restoring in airplane mode"
    fi
    local temp
    temp="$(mktemp)"
    for scenario in overExisting cleanInstall; do
        adb -e install --no-incremental -t -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
        if [[ "$scenario" == cleanInstall ]]; then
            probe abandonPreview RestoreTest
            adb -e shell am force-stop "$package"
        fi
        probe "$scenario" RestoreTest
        adb -e shell am force-stop "$package"
        adb -e install --no-incremental -t -r .baseline5/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
        probe reopen SchemaTenProbe
        if [[ "$scenario" == overExisting ]]; then
            adb -e exec-out run-as "$package" cat files/synthetic.zip > "$temp"
            adb -e shell pm clear "$package" | grep -q Success
            adb -e shell run-as "$package" mkdir -p files
            adb -e shell -T "run-as $package sh -c 'cat > files/synthetic.zip'" < "$temp"
        fi
    done
    rm -f "$temp"
)

api="$(adb -e shell getprop ro.build.version.sdk | tr -d '\r')"
for baseline in 2 3 4 5; do
    echo "Debug upgrade from v0.$baseline.0"
    masked=true
    seed
    verify_upgrade
    if [[ "$baseline" == 5 ]]; then restore_fixture; fi
    cleanup
    if [[ "$api" == 35 ]]; then
        echo "Optimized upgrade from v0.$baseline.0"
        masked=false
        seed
        expected='৳48,099.50'
        if [[ "$baseline" == 5 ]]; then expected='৳1,135.01'; fi
        bash .github/scripts/release-smoke.sh "$expected"
        adb -e shell am force-stop "$package"
        verify_upgrade
        cleanup
        adb -e shell cmd uimode night no
    fi
done
