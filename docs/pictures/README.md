# The pictures of the README

None of them is a photo of a real tablet or phone. Every location and speed comes from the synthetic route in
[`deck/src/debug/assets/drive.csv`](../../deck/src/debug/assets/drive.csv), and every place, song, artist, station and cover
is invented and must stay so.

| Picture | Made from |
|---|---|
| `home-day`, `home-night`, `music-day`, `music-night`, `radio-day`, `radio-night`, `everything-day`, `everything-night` (each in `-en` and `-tr`) | the real Compose screens of `:deck`, rendered on the JVM at 1280×800 by `ReadmePicturesTest` using `drive.csv` |
| `phone-en.png`, `phone-tr.png` | the real `:phone` status screen (`MainActivity`), rendered on the JVM at 420×720 by `PhoneReadmePicturesTest` |
| `icon-*.svg`, `icons.svg` | the adaptive icon vector drawables that Android uses, converted to SVG by `scripts/icon-pictures.py` |
| `map.png` | an Android 10 emulator in CI: Organic Maps following the replayed `drive.csv` route with the deck's two overlay buttons, palette-optimized to stay under 300 KB |

## Make them again

All except `map.png` (and optimizing `map.png` if it exceeds 300 KB), with JDK 17+ and an Android SDK in `ANDROID_HOME`:

```bash
BT_GPS_DECK_IMAGES="$PWD/docs/pictures" ./scripts/readme-pictures.sh
```

Without `BT_GPS_DECK_IMAGES` set, both `ReadmePicturesTest` and `PhoneReadmePicturesTest` are skipped automatically so normal
`./gradlew test` and `./scripts/qa-gate.sh` runs stay fast and never rewrite committed images.

The map comes from the CI run of a pull request, where `scripts/emulator-check.py` captures it at the end. Download the
`emulator-29` artifact from that run and copy its `map.png` here, then run the script above to keep it under 300 KB.
Never draw or edit a map by hand. The map data is © OpenStreetMap contributors, and the README must keep that attribution.

Inspect every picture before committing it.
