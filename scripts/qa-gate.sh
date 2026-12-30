#!/usr/bin/env bash
# The one check to run before a pull request: unit tests, lint and builds, then the promises about the APKs.
set -euo pipefail
cd "$(dirname "$0")/.."

./gradlew --console=plain test lint assembleRelease assembleDebug

sdk="${ANDROID_HOME:-$(sed -n 's/^sdk\.dir=//p' local.properties 2>/dev/null || true)}"
aapt2="$(find "$sdk/build-tools" -name aapt2 2>/dev/null | sort -V | tail -n 1 || true)"
if [[ -z "$aapt2" ]]; then
    echo "QA gate: aapt2 not found. Set ANDROID_HOME to an Android SDK with build-tools." >&2
    exit 1
fi

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failed=0

fail() {
    echo "  FORBIDDEN: $1"
    failed=1
}

# Reads the finished APK, so whatever a library adds to the manifest or the code is seen too.
check_apk() {
    local apk="$1" out="$work/$2"
    mkdir "$out"
    echo "$apk"
    "$aapt2" dump permissions "$apk" > "$out/permissions"
    sed -n "s/^uses-permission.*name='\([^']*\)'.*/  \1/p" "$out/permissions"
    # The app that knows where the driver is must not be online, and the one that is online must not know it.
    local forbidden="INTERNET"
    if [[ "$3" == radio ]]; then
        forbidden="ACCESS_[A-Z_]*LOCATION|BLUETOOTH[A-Z_]*|NEARBY_WIFI_DEVICES"
    fi
    local found
    while read -r found; do
        fail "$found"
    done < <(grep -oE "'android\.permission\.($forbidden)'" "$out/permissions" | tr -d "'" | sort -u)

    unzip -q "$apk" 'classes*.dex' -d "$out"
    # A class name is stored in a dex file as plain text, like Lcom/google/firebase/FirebaseApp;
    for group in com/google/android/gms com/google/firebase; do
        if grep -qaF "L$group/" "$out"/classes*.dex; then
            fail "${group//\//.}"
        fi
    done
}

# Release is what ships, debug is what gets installed from CI.
for app in phone deck radio; do
    check_apk "$app/build/outputs/apk/release/$app-release-unsigned.apk" "$app-release" "$app"
    check_apk "$app/build/outputs/apk/debug/$app-debug.apk" "$app-debug" "$app"
done

# Signing as for a release, with a key that is thrown away. So a broken script is noticed here and not on the day of a release.
echo "Signing"
export KEYSTORE_PASSWORD="only-for-this-check"
keytool -genkeypair -keystore "$work/throwaway.jks" -storepass:env KEYSTORE_PASSWORD -alias throwaway -keyalg RSA \
    -dname "CN=Throwaway" 2> /dev/null
ANDROID_HOME="$sdk" ./scripts/sign-release.sh "$work/throwaway.jks" throwaway "$work/signed" > "$work/signing" \
    || fail "a release that cannot be signed"
if KEYSTORE_PASSWORD=android ANDROID_HOME="$sdk" \
    ./scripts/sign-release.sh keystore/debug.keystore androiddebugkey "$work/debug-signed" > /dev/null 2> "$work/refused"; then
    fail "a release with the debug key"
elif ! grep -q "This is the debug key" "$work/refused"; then
    fail "not told why the debug key was refused: $(cat "$work/refused")"
fi

if ((failed)); then
    echo "QA gate FAILED"
    exit 1
fi
echo "QA gate passed"
