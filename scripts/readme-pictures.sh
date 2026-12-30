#!/usr/bin/env bash
# Makes the pictures of the README again, except the one with the map: see docs/pictures/README.md.
set -euo pipefail
cd "$(dirname "$0")/.."

./gradlew --console=plain :deck:testDebugUnitTest --tests '*ReadmePicturesTest' --rerun
cp deck/build/readme/*.png docs/pictures/
./scripts/icon-pictures.py
