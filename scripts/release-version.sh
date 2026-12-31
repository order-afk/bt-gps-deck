#!/usr/bin/env bash
# Writes the version of the next release into gradle.properties, and prints it.
#
#     git ls-remote --tags origin | scripts/release-version.sh [version]
#
# Without a version it is the one after the newest tag: v0.1, v0.2, ... With one, it has to be higher than every tag. The code that Android
# compares comes from the version, so it always goes up with it: 1.2.3 is 10203.
set -euo pipefail
cd "$(dirname "$0")/.."

code() { # of a version like 1.2 or 1.2.3
    [[ "$1" =~ ^(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)(\.(0|[1-9][0-9]?))?$ ]] || return 1
    echo $((BASH_REMATCH[1] * 10000 + BASH_REMATCH[2] * 100 + ${BASH_REMATCH[4]:-0}))
}

newest=0
while read -r line; do
    tag="${line##*/v}"
    if tagged="$(code "${tag%^\{\}}")" && ((tagged > newest)); then newest=$tagged; fi
done

version="${1:-}"
if [[ -z "$version" ]]; then
    if ((newest == 0)); then
        version=0.1
    else
        version="$((newest / 10000)).$((newest / 100 % 100 + 1))"
    fi
fi
if ! next="$(code "$version")" || ((next == 0)); then
    echo "\"$version\" is no version. Write it like 1.2 or 1.2.3, with every number below 100." >&2
    exit 1
fi
if ((next <= newest)); then
    echo "$version is not higher than the newest release. Android would not install it as an update." >&2
    exit 1
fi
sed -i.old -e "s/^app\.versionCode=.*/app.versionCode=$next/" -e "s/^app\.versionName=.*/app.versionName=$version/" gradle.properties
rm gradle.properties.old
echo "$version"
