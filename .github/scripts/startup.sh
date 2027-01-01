#!/usr/bin/env bash
# Timings are Android first display. Separately verify that the balance becomes usable.
set -euo pipefail
[[ "$GITHUB_ACTIONS" == true && "$(adb -e shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
package=com.shawkikjoha.finora
adb -e install --no-incremental -t app/build/outputs/apk/release/app-release.apk
adb -e install --no-incremental -t app/build/outputs/apk/androidTest/release/app-release-androidTest.apk
adb -e shell am instrument -w -e class "$package.PerformanceProbe#everyday" \
    "$package.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r' | tee "$RUNNER_TEMP/seed.log"
grep -Fx 'OK (1 test)' "$RUNNER_TEMP/seed.log" || { adb -e logcat -d -b crash -t 60; exit 1; }
adb -e shell wm dismiss-keyguard
for sample in {1..5}; do
    adb -e shell am force-stop "$package"
    for mode in cold warm; do
        flags=()
        if [[ "$mode" == warm ]]; then flags=(-f 0x10008000); fi
        out="$(adb -e shell am start -W "${flags[@]}" -n "$package/.MainActivity" | tr -d '\r')"
        elapsed="$(awk '/^TotalTime:/ {print $2}' <<< "$out")"
        [[ "$elapsed" =~ ^[0-9]+$ ]]
        echo "FinoraStart sample=$sample $mode=$elapsed"
        for attempt in {1..5}; do
            if adb -e shell uiautomator dump /data/local/tmp/ready.xml >/dev/null &&
                adb -e exec-out cat /data/local/tmp/ready.xml | grep -F '1,224.90' >/dev/null; then break; fi
            if [[ "$attempt" == 5 ]]; then exit 1; fi
        done
        current="$(adb -e shell pidof "$package" | tr -d '\r')"
        if [[ "$mode" == cold ]]; then pid="$current"; else [[ "$pid" == "$current" ]]; fi
    done
done
adb -e uninstall "$package.test"
adb -e uninstall "$package"
