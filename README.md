# bt-gps-deck

Turns an Android tablet without GPS into a car navigation screen. A phone sends its position over Bluetooth, and
the tablet hands it to [Organic Maps](https://organicmaps.app). Neither of these two apps can use the internet. A third one,
which is optional, plays internet radio and knows nothing about the position.

| Module | What it is | Installed on |
|---|---|---|
| `:phone` | sends the position (`app.btgpsdeck.phone`, Android 12 or later) | phone |
| `:deck` | receives it and feeds Organic Maps (`app.btgpsdeck.deck`, Android 10 or later) | tablet |
| `:radio` | plays internet radio for the deck (`app.btgpsdeck.radio`, Android 10 or later), optional | tablet |
| `:core` | shared rules and wire format, pure Kotlin | |

The apps speak Turkish on a device that is set to Turkish, and English on every other. Each says how to keep it from being closed
in the background, in the words of the device's maker.

- Design: [`docs/superpowers/specs/2026-12-26-bt-gps-deck-design.md`](docs/superpowers/specs/2026-12-26-bt-gps-deck-design.md)
- Look and layout of the deck: [`docs/superpowers/specs/2026-12-30-horizon-design.md`](docs/superpowers/specs/2026-12-30-horizon-design.md)
- Plan and progress: [`docs/superpowers/plans/2026-12-26-bt-gps-deck.md`](docs/superpowers/plans/2026-12-26-bt-gps-deck.md)
- What comes next: [`docs/superpowers/plans/2026-12-30-every-tablet-roadmap.md`](docs/superpowers/plans/2026-12-30-every-tablet-roadmap.md)
- What still has to be tried on the real devices: [`docs/DEVICE_CHECKLIST.md`](docs/DEVICE_CHECKLIST.md)

## Install

Open the latest CI run of a pull request, download `debug-apks`, and install `phone-debug.apk` on the phone and
`deck-debug.apk` on the tablet, and `radio-debug.apk` too if you want the radio. Install a newer build over the old one. Do not uninstall first: that also removes
the app's permissions and settings.

## Radio

With `:radio` installed the deck has a "Radyo" with large tiles, unless another radio app was chosen. A few Turkish stations are
there from the start. Before the drive, search, add, sort and remove stations in the app itself. The list comes from
[Radio Browser](https://www.radio-browser.info), which counts how often a station is played.

- **It uses mobile data** when the tablet is online through the phone: about 29 MB per hour at 64 kbit/s and 58 MB at 128. The app
  shows this for each station.
- **Plain http is allowed in `:radio`, and only there.** Many stations offer nothing else. Whoever runs the network can then see
  and change what is played. The search itself always uses https.
- The deck and the radio know each other by their signature, so both have to be signed with the same key.

## Try the deck without a phone

Debug builds of `:deck` can play a drive on an emulator or a tablet. It takes the place of the phone until
the app is stopped.

```bash
adb shell am start -n app.btgpsdeck.deck/.replay.ReplayActivity
```

The bundled `drive.csv` is made up: 200 seconds in Istanbul with a red light and a tunnel. To play another one, push it
to `/sdcard/Android/data/app.btgpsdeck.deck/files/drive.csv`.

## Build

Needs JDK 17 or later and an Android SDK in `ANDROID_HOME`.

```bash
./scripts/qa-gate.sh
```

This is what CI runs: unit tests, lint, all builds, and a check of the APKs: no `INTERNET` in `:phone` and
`:deck`, no location and no Bluetooth in `:radio`, and no Google Play services or Firebase in any of them.

After that, CI installs `deck-debug.apk` and the newest Organic Maps on two emulators, Android 10 without and Android 15 with
Google services, plays the bundled drive, and checks that Organic Maps follows it. With an emulator running and Organic Maps
downloaded from its [releases](https://github.com/organicmaps/organicmaps/releases) (`*-web-release.apk`):

```bash
./scripts/emulator-check.py deck/build/outputs/apk/debug/deck-debug.apk organicmaps.apk emulator
```

Debug builds are signed with the committed `keystore/debug.keystore`, which is what lets them install over each
other. It protects nothing and must never sign a release. Release builds come out unsigned, and release keys stay
out of git.

## License

Copyright (C) 2026 order-afk

`GPL-3.0-or-later`: GNU General Public License v3.0 or any later version. The full text is in [`LICENSE`](LICENSE).
