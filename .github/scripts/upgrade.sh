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
    grep -Fxq 'OK (1 test)' <<< "$result" || { adb -e logcat -d -b crash -t 60; exit 1; }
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
if [[ "${1:-}" != profile ]]; then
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

fi

# Repeat on independent ledgers, including a new process after every restore.
baseline=5
masked=false
candidate=app/build/outputs/apk
variant=debug
if [[ "${1:-}" == profile ]]; then
    variant=release
    adb -e shell cmd connectivity airplane-mode enable
    adb -e shell svc wifi disable
    adb -e shell svc data disable
    [[ "$(adb -e shell settings get global airplane_mode_on | tr -d '\r')" == 1 ]]
    bash .github/scripts/startup.sh
fi
for sample in {1..5}; do
    echo "FinoraSample api=$api build=$variant sample=$sample"
    since="$(adb -e shell date +%s | tr -d '\r').000"
    seed
    probe seedVolume SchemaTenProbe
    adb -e shell am force-stop "$package"
    adb -e install --no-incremental -t -r "$candidate/$variant/app-$variant.apk"
    adb -e install --no-incremental -t -r "$candidate/androidTest/$variant/app-$variant-androidTest.apk"
    probe roundTrip ReleaseIntegrationTest
    adb -e shell am force-stop "$package"
    probe reopen ReleaseIntegrationTest
    adb -e logcat -d -T "$since" -s FinoraRelease:I | grep "FinoraRelease"
    if [[ "$variant" == release ]]; then
        adb -e shell am force-stop "$package"
        probe activity PerformanceProbe
        adb -e logcat -d -T "$since" -s FinoraUI:I | grep FinoraUI
    fi
    cleanup
done
if [[ "$variant" == release ]]; then exit 0; fi

# Isolated install for app lock tests. Never enroll a PIN in the normal test suite.
adb -e install --no-incremental -t app/build/outputs/apk/debug/app-debug.apk
adb -e install --no-incremental -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
# Repeat the historically intermittent cold screen transitions in separate processes.
if [[ "$api" == 30 || "$api" == 35 ]]; then
    for pass in 1 2; do
        probe openDpsWithoutPostingFutureInstallments ui.accounts.SavingsScreenTest
        probe createGoalWithInitialSavingsAndReleaseWithoutPostingCash ui.accounts.SavingsScreenTest
        probe openingBalanceCollectionAndCorrection ui.accounts.DebtScreenTest
        echo "Cold savings, goal and debt pass $pass"
    done
fi
lock_phase() {
    local phase="$1" result
    result="$(adb -e shell am instrument -w -e lockFixture yes -e class "$package.LockTest#$phase" \
        "$package.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r')"
    printf '%s\n' "$result"
    grep -Fxq 'OK (1 test)' <<< "$result" || { adb -e logcat -d -b crash -t 60; exit 1; }
    echo "App lock phase passed: $phase"
    adb -e shell am force-stop "$package"
}
notification_phase() {
    local phase="$1" result suite=NotificationTest
    if [[ "$phase" == unlockedNavigation ]]; then suite=ReminderNavigationTest; fi
    result="$(adb -e shell am instrument -w -e lockFixture yes -e class "$package.$suite#$phase" \
        "$package.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r')"
    printf '%s\n' "$result"
    grep -Fxq 'OK (1 test)' <<< "$result" || { adb -e logcat -d -b crash -t 60; exit 1; }
    echo "Notification phase passed: $phase"
}
lock_phase enroll
if [[ "$api" -ge 33 ]]; then
    notification_phase denied
    adb -e shell pm grant "$package" android.permission.POST_NOTIFICATIONS
fi
if [[ "$api" == 35 ]]; then
    notification_phase prepareReboot
    # Instrumentation can leave the package stopped, suppressing boot broadcasts.
    adb -e shell am start -W -n "$package/.MainActivity"
    adb -e shell input keyevent KEYCODE_HOME
    wait_for_tick() {
        for attempt in {1..120}; do
            if adb -e shell dumpsys alarm | grep -F -A5 "$package" | grep -F 'tick' >/dev/null; then return 0; fi
            sleep 1
        done
        adb -e shell dumpsys package "$package" | grep 'stopped=' || true
        adb -e shell dumpsys alarm | grep -F "$package" || true
        return 1
    }
    wait_for_tick
    echo "Finora alarm registered before reboot"
    # PackageManager writes per-user stopped state asynchronously. Let it persist
    # the launch before adb reboot interrupts the emulator.
    adb -e shell dumpsys package "$package" | grep -F "stopped=false"
    sleep 20
    adb -e shell sync
    before="$(adb -e shell settings get global boot_count | tr -d '\r')"
    adb -e reboot
    timeout 180 adb -e wait-for-device
    for attempt in {1..120}; do
        if [[ "$(adb -e shell getprop sys.boot_completed | tr -d '\r')" == 1 ]]; then break; fi
        if [[ "$attempt" == 120 ]]; then exit 1; fi
        sleep 2
    done
    after="$(adb -e shell settings get global boot_count | tr -d '\r')"
    [[ "$after" -gt "$before" ]]
    adb -e shell wm dismiss-keyguard
    # Check the receiver rearmed Android before reopening the app.
    wait_for_tick
    notification_phase afterReboot
    echo "Emulator reboot verified before locked cold start"
fi
lock_phase coldStart
if [[ "$api" == 35 ]]; then
    offline="$(adb -e shell settings get global airplane_mode_on | tr -d '\r')"
    restore_emulator_state() {
        adb -e shell cmd power set-mode 0 || true
        adb -e shell dumpsys battery reset || true
        if [[ "$offline" == 0 ]]; then adb -e shell cmd connectivity airplane-mode disable; fi
    }
    trap restore_emulator_state EXIT
    if [[ "$offline" == 0 ]]; then adb -e shell cmd connectivity airplane-mode enable; fi
    [[ "$(adb -e shell settings get global airplane_mode_on | tr -d '\r')" == 1 ]]
    echo "Testing notifications in airplane mode"
    # PowerManager may still see a charging battery immediately after unplug.
    # Retry only the setup, never notification posting or its assertions.
    adb -e shell dumpsys battery unplug
    for attempt in {1..10}; do
        adb -e shell cmd power set-mode 1
        if [[ "$(adb -e shell settings get global low_power | tr -d '\r')" == 1 ]]; then break; fi
        if [[ "$attempt" == 10 ]]; then
            adb -e shell dumpsys battery
            echo "Battery saver unavailable on the test emulator" >&2
            exit 1
        fi
        sleep 1
    done
fi
for phase in deliver lockedNavigation; do
    notification_phase "$phase"
    if [[ "$api" == 35 && "$phase" == deliver ]]; then
        adb -e shell cmd power set-mode 0
        adb -e shell dumpsys battery reset
        echo "Notification posting and snooze passed in battery saver"
    fi
    adb -e shell am force-stop "$package"
done
lock_phase changeAndTimeout
if [[ "$api" == 35 ]]; then lock_phase privateRecents; fi
lock_phase disableAfterRestart
lock_phase disabledColdStart
# Independent repeats on API 35. notification_phase exits on the first failure.
notification_phase unlockedNavigation
if [[ "$api" == 35 ]]; then
    notification_phase unlockedNavigation
    notification_phase unlockedNavigation
fi
notification_phase paymentAndRestore
if [[ "$api" == 35 ]]; then notification_phase channelRecovery; fi
if [[ "$api" == 35 ]]; then
    # Disposable emulator, still offline. Keep the normal suite at its original display settings.
    (
        cutout=com.android.internal.display.cutout.emulation.tall
        trap 'adb -e shell cmd overlay disable --user 0 "$cutout"' EXIT
        adb -e shell cmd overlay enable --user 0 "$cutout"
        adb -e shell am force-stop "$package"
        result="$(adb -e shell am instrument -w -e windowFixture yes -e class "$package.WindowTest#offlineRotationWithCutout" \
            "$package.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r')"
        printf '%s\n' "$result"
        grep -Fxq 'OK (1 test)' <<< "$result" || { adb -e logcat -d -b crash -t 60; exit 1; }
        echo "Offline navigation and cutout rotation passed"
    )
fi
# Check synthetic sensitive strings without printing any matching log lines.
adb -e logcat -d -v brief | python3 -c '
import sys
if any(marker in line for line in sys.stdin for marker in ("synthetic-private-passphrase", "Private payment 781")):
    sys.exit("Private fixture text appeared in logcat")
'
echo "No private reminder or passphrase marker in logcat"
cleanup
