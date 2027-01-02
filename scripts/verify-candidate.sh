#!/usr/bin/env bash
# Supply the trusted certificate digest separately from the APK under test.
set -euo pipefail
apk="${1:?Expected a signed APK path}"
fingerprint="$(printf '%s' "${2:?Expected the trusted certificate SHA-256}" | tr -d '[:space:]:' | tr A-F a-f)"
[[ "$fingerprint" =~ ^[0-9a-f]{64}$ ]] || { echo "Invalid certificate fingerprint" >&2; exit 1; }
tools="${BUILD_TOOLS:-$(dirname "$(find "${ANDROID_HOME:?Set ANDROID_HOME}/build-tools" -name apksigner | sort -V | tail -1)")}"
signature="$("$tools/apksigner" verify --verbose --print-certs "$apk")"
printf '%s\n' "$signature"
# Read the verified signer certificates directly. Tool output varies by Build Tools version.
actual="$(java -cp "$tools/lib/apksigner.jar" "$(dirname "$0")/CandidateSigner.java" "$apk")"
[[ "$actual" == "$fingerprint" ]] || { echo "Unexpected APK signing identity" >&2; exit 1; }
metadata="$("$tools/aapt" dump badging "$apk")"
grep -F "package: name='com.shawkikjoha.finora' versionCode='7' versionName='1.0.0'" <<< "$metadata"
grep -Fx "sdkVersion:'26'" <<< "$metadata"
grep -Fx "targetSdkVersion:'37'" <<< "$metadata"
if grep -Eq "^application-debuggable" <<< "$metadata"; then
    echo "Debuggable build" >&2
    exit 1
fi
permissions="$("$tools/aapt" dump permissions "$apk")"
for permission in INTERNET ACCESS_NETWORK_STATE REQUEST_INSTALL_PACKAGES; do
    grep -Fq "android.permission.$permission'" <<< "$permissions"
done
sha256sum "$apk"
