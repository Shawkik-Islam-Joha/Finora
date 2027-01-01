#!/usr/bin/env bash
set -euo pipefail
[[ "$GITHUB_ACTIONS" == true && "$(adb -e shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
package=com.shawkikjoha.finora
packages="$(adb -e shell pm list packages | tr -d '\r')"
if grep -Ex 'package:com[.]shawkikjoha[.]finora([.]test)?' <<< "$packages"; then exit 1; fi
api="$(adb -e shell getprop ro.build.version.sdk | tr -d '\r')"
code="$(awk '/versionCode =/{print $3}' app/build.gradle.kts)"
((code == 7))
if ((api >= 30)); then
    adb -e shell cmd connectivity airplane-mode enable
    adb -e shell svc wifi disable
    adb -e shell svc data disable
    [[ "$(adb -e shell settings get global airplane_mode_on | tr -d '\r')" == 1 ]]
else
    # Oreo lacks cmd connectivity airplane-mode. A settings flag alone does
    # not disconnect the radios. Check the resulting default network below.
    for radio in wifi data; do
        echo "Disabling $radio on API $api"
        adb -e shell svc "$radio" disable || [[ $? == 137 ]]
    done
    for attempt in {1..15}; do
        network="$(adb -e shell dumpsys connectivity | tr -d '\r' | grep -i 'Active default network:' || true)"
        echo "API $api $network"
        if grep -Eiq 'Active default network: (none|null)$' <<< "$network"; then break; fi
        if [[ "$attempt" == 15 ]]; then exit 1; fi
        sleep 1
    done
fi

install_pair() {
    adb -e install --no-incremental -t -r "$1/app/build/outputs/apk/debug/app-debug.apk"
    adb -e install --no-incremental -t -r "$1/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
}
probe() {
    local result
    result="$(adb -e shell am instrument -w -e origin "$origin" -e candidateCode "$code" \
        -e class "$package.${2:-InstallUiProbe}#$1" "$package.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r')"
    printf '%s\n' "$result"
    grep -Fxq 'OK (1 test)' <<< "$result"
    adb -e shell am force-stop "$package"
    echo "API $api $origin passed $1"
}
cleanup() {
    adb -e uninstall "$package.test"
    adb -e uninstall "$package"
}

if [[ "$api" == 35 ]]; then
    bash .github/scripts/release-smoke.sh "" "$code"
    python3 .github/scripts/launcher-check.py clean
    adb -e uninstall "$package"
fi

origin=clean
install_pair .
probe offlineSetup
if ((api >= 33)); then adb -e shell pm grant "$package" android.permission.POST_NOTIFICATIONS; fi
probe optIn
probe restart
cleanup

for origin in tagged9 post7; do
    for variant in debug optimized; do
        if [[ "$variant" == optimized && "$api" != 35 ]]; then continue; fi
        echo "Upgrading $origin to $variant code $code"
        install_pair ".$origin"
        probe seed InstallProbe
        if [[ "$variant" == optimized ]]; then
            expected='৳1,135.01'
            if [[ "$origin" == post7 ]]; then expected=locked; fi
            bash .github/scripts/release-smoke.sh "$expected" "$code"
            if [[ "$origin" == tagged9 ]]; then python3 .github/scripts/launcher-check.py upgrade; fi
        fi
        # Android enforces the same signer for -r. Only replace binaries for inspection.
        install_pair .
        probe upgraded
        probe upgraded
        cleanup
    done
done

# Only the synthetic ZIP and independent row oracle cross the uninstall boundary.
temp="$(mktemp -d)"
trap 'rm -rf "$temp"' EXIT
for origin in tagged9 current; do
    if [[ "$origin" == tagged9 ]]; then install_pair .tagged9; else install_pair .; fi
    probe writeArchive InstallProbe
    for file in source.zip install-fixture.txt; do
        adb -e exec-out run-as "$package" cat "files/$file" > "$temp/$file"
        test -s "$temp/$file"
    done
    cleanup
    install_pair .
    adb -e shell run-as "$package" mkdir -p files
    for file in source.zip install-fixture.txt; do
        adb -e shell -T "run-as $package sh -c 'cat > files/$file'" < "$temp/$file"
    done
    probe interrupt RecoveryProbe
    probe verifyOriginal RecoveryProbe
    probe replace RecoveryConfirmationProbe
    for phase in verifyReplacement recoverSafety verifySafety; do
        probe "$phase" RecoveryProbe
    done
    cleanup
done
