#!/usr/bin/env bash
# Signs the unsigned release builds of all three apps with one key, and checks what came out.
#
#     scripts/sign-release.sh <keystore> <alias> <folder for the signed APKs>
#
# The password comes from KEYSTORE_PASSWORD, so that it is in no command line and no log. The key in it has the same one, as
# keytool has made them since Java 9.
# Run `./gradlew assembleRelease` first.
set -euo pipefail
cd "$(dirname "$0")/.."

if (($# != 3)); then
    sed -n '4p' "$0" >&2
    exit 2
fi
keystore="$1" alias="$2" out="$3"
: "${KEYSTORE_PASSWORD:?is not set}"
export KEYSTORE_PASSWORD

tools="$(find "${ANDROID_HOME:?is not set}/build-tools" -name apksigner | sort -V | tail -n 1)"
tools="$(dirname "${tools:?no apksigner in ANDROID_HOME}")"

fingerprint() {
    openssl dgst -sha256 -r | cut -d ' ' -f 1
}
certificate() { # of the key in a keystore
    # On a mistake keytool says so where the certificate should be.
    keytool -exportcert -keystore "$1" -alias "$2" -storepass:env KEYSTORE_PASSWORD || {
        echo "No key \"$2\" can be read from $1. Is the password right, and the file whole?" >&2
        return 1
    }
}

# The debug key is public. An app signed with it could be replaced by anybody.
debug="$(KEYSTORE_PASSWORD=android certificate keystore/debug.keystore androiddebugkey | fingerprint)"
ours="$(certificate "$keystore" "$alias" | fingerprint)"
: "${ours:?could not read certificate fingerprint}"
if [[ "$ours" == "$debug" ]]; then
    echo "This is the debug key. It must never sign a release." >&2
    exit 1
fi

version="$(sed -n 's/^app\.versionName=//p' gradle.properties)"
: "${version:?app.versionName is missing in gradle.properties}"
stage="$(mktemp -d)"
trap 'rm -rf "$stage"' EXIT
apks=()
for app in phone deck radio; do
    name="bt-gps-$app-$version.apk"
    apk="$stage/$name"
    "$tools/zipalign" -f -P 16 4 "$app/build/outputs/apk/release/$app-release-unsigned.apk" "$apk"
    "$tools/apksigner" sign --ks "$keystore" --ks-key-alias "$alias" \
        --ks-pass env:KEYSTORE_PASSWORD --v4-signing-enabled false "$apk"
    "$tools/zipalign" -c -P 16 4 "$apk"
    # The deck knows its radio by the key, so all three have to have exactly this one.
    signers="$("$tools/apksigner" verify --print-certs "$apk" | sed -n 's/^.*certificate SHA-256 digest: //p' | sort -u)"
    if [[ "$signers" != "$ours" ]]; then
        echo "$apk is signed by \"$signers\" and not by $ours" >&2
        exit 1
    fi
    apks+=("$name")
done
(cd "$stage" && sha256sum "${apks[@]}" > SHA256SUMS)
mkdir -p "$out"
rm -f "$out"/bt-gps-*.apk "$out/SHA256SUMS"
mv "$stage"/* "$out/"
for name in "${apks[@]}"; do
    echo "$out/$name"
done
echo "Signed with the key $ours"
