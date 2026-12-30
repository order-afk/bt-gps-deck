# bt-gps-deck

Turns an Android tablet without GPS into a car navigation screen. A phone sends its position over Bluetooth, and
the tablet hands it to [Organic Maps](https://organicmaps.app). Neither app can use the internet.

| Module | What it is | Installed on |
|---|---|---|
| `:phone` | sends the position (`app.btgpsdeck.phone`, Android 12 or later) | phone |
| `:deck` | receives it and feeds Organic Maps (`app.btgpsdeck.deck`, Android 10 or later) | tablet |
| `:core` | shared rules and wire format, pure Kotlin | |

- Design: [`docs/superpowers/specs/2026-12-26-bt-gps-deck-design.md`](docs/superpowers/specs/2026-12-26-bt-gps-deck-design.md)
- Look and layout of the deck: [`docs/superpowers/specs/2026-12-30-horizon-design.md`](docs/superpowers/specs/2026-12-30-horizon-design.md)
- Plan and progress: [`docs/superpowers/plans/2026-12-26-bt-gps-deck.md`](docs/superpowers/plans/2026-12-26-bt-gps-deck.md)
- What comes next: [`docs/superpowers/plans/2026-12-30-every-tablet-roadmap.md`](docs/superpowers/plans/2026-12-30-every-tablet-roadmap.md)
- What still has to be tried on the real devices: [`docs/DEVICE_CHECKLIST.md`](docs/DEVICE_CHECKLIST.md)

## Install

Open the latest CI run of a pull request, download `debug-apks`, and install `phone-debug.apk` on the phone and
`deck-debug.apk` on the tablet. Install a newer build over the old one. Do not uninstall first: that also removes
the app's permissions and settings.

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

This is what CI runs: unit tests, lint, both builds, and a check that no APK has the `INTERNET` permission, Google
Play services or Firebase.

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
