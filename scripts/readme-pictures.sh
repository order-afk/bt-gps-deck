#!/usr/bin/env bash
# Regenerates the README screenshots from the real UI code and synthetic drive.csv data, plus the SVG app icons.
# Also optimizes map.png if it exceeds the 300 KB budget and checks per-file (<= 300 KB) and total (<= 2 MB) limits.
# See docs/pictures/README.md.
set -euo pipefail
cd "$(dirname "$0")/.."

OUT="${BT_GPS_DECK_IMAGES:-$PWD/docs/pictures}"
mkdir -p "$OUT"
export BT_GPS_DECK_IMAGES="$OUT"

./gradlew --console=plain \
    :deck:testDebugUnitTest --tests '*ReadmePicturesTest' \
    :phone:testDebugUnitTest --tests '*PhoneReadmePicturesTest' \
    --rerun

./scripts/icon-pictures.py

python3 - "$OUT" <<'PY'
import sys
from pathlib import Path
from PIL import Image

out = Path(sys.argv[1])
max_file = 300 * 1024
max_total = 2 * 1024 * 1024

map_png = out / "map.png"
if map_png.is_file() and map_png.stat().st_size > max_file:
    with Image.open(map_png) as img:
        quantized = img.convert("RGB").quantize(
            colors=256,
            method=Image.Quantize.MEDIANCUT,
            dither=Image.Dither.NONE,
        )
        quantized.save(map_png, format="PNG", optimize=True)

files = sorted(p for p in out.iterdir() if p.is_file() and p.suffix.lower() in {".png", ".svg"})
total = 0
failed = False
for path in files:
    size = path.stat().st_size
    total += size
    dims = ""
    if path.suffix.lower() == ".png":
        with Image.open(path) as img:
            dims = f"{img.width}x{img.height} "
    status = "OK"
    if size > max_file:
        status = "TOO LARGE (> 300 KB)"
        failed = True
    print(f"{path.name:28s} {dims:10s} {size / 1024:6.1f} KB  {status}")

print(f"TOTAL: {total / 1024:.1f} KB ({len(files)} files)")
if total > max_total:
    print("ERROR: total size exceeds 2 MB budget", file=sys.stderr)
    failed = True
if failed:
    sys.exit(1)
PY
