# The pictures of the README

None of them is a photo of a real tablet. Every place, song, artist, station and cover in them is invented, and has to stay so.

| Picture | Made from |
|---|---|
| `home-day`, `home-night`, `music`, `radio`, `everything`, each in `-en` and `-tr` | the real screens of `:deck`, drawn on the JVM at 1280x800 by `ReadmePicturesTest` |
| `icon-*.svg`, `icons.svg` | the icon files that Android uses, turned into SVG by `scripts/icon-pictures.py` |
| `map.png` | an emulator with Android 10 in CI: Organic Maps follows the replayed drive, with the two buttons of the deck over it |

## Make them again

All but the map, with JDK 17 or later and an Android SDK in `ANDROID_HOME`:

```bash
./scripts/readme-pictures.sh
```

The map comes from the CI run of a pull request, where `scripts/emulator-check.py` takes it at the end. Download the artifact
`emulator-29` of that run and copy its `map.png` here. Never draw or edit a map by hand. The map data in it is
© OpenStreetMap contributors, and the README has to say so.

Look at every picture before you commit it.
