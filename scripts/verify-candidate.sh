#!/usr/bin/env bash
# Supply the trusted certificate digest separately from the APK under test.
set -euo pipefail
apk="${1:?Expected a signed APK path}"
fingerprint="$(printf '%s' "${2:?Expected the trusted certificate SHA-256}" | tr -d '[:space:]:' | tr A-F a-f)"
[[ "$fingerprint" =~ ^[0-9a-f]{64}$ ]] || { echo "Invalid certificate fingerprint" >&2; exit 1; }
tools="${BUILD_TOOLS:-$(dirname "$(find "${ANDROID_HOME:?Set ANDROID_HOME}/build-tools" -name apksigner | sort -V | tail -1)")}"
signature="$("$tools/apksigner" verify --verbose --print-certs "$apk")"
actual="$(awk '/^Signer #[0-9]+ certificate SHA-256 digest:/ {print $NF}' <<< "$signature")"
[[ "$actual" == "$fingerprint" ]] || { echo "Unexpected APK signing identity" >&2; exit 1; }
metadata="$("$tools/aapt" dump badging "$apk")"
grep -F "package: name='com.shawkikjoha.finora' versionCode='7' versionName='1.0.0'" <<< "$metadata"
grep -Fx "sdkVersion:'26'" <<< "$metadata"
grep -Fx "targetSdkVersion:'37'" <<< "$metadata"
if grep -Eq "^application-debuggable|android.permission.INTERNET" <<< "$metadata"; then
    echo "Debuggable or network-enabled build" >&2
    exit 1
fi
printf '%s\n' "$signature"
sha256sum "$apk"
