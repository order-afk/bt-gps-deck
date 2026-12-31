# bt-gps-deck

**English** · [Türkçe](README.tr.md)

Turns an Android tablet without GPS into a car navigation screen. Your phone sends its position over Bluetooth, and the tablet
hands it to [Organic Maps](https://organicmaps.app), a free map that works offline.

![The home screen by day: speed, clock, and large buttons for the map, two places and the music](docs/pictures/home-day-en.png)

Many cheap tablets have a good screen and no GPS chip, so a map on them cannot follow the car. The phone in your pocket has one.
These apps bring the two together, and add a home screen with buttons large enough for the car.

## What it does

- **The map follows the car.** Open the app on the tablet, and the phone starts to send by itself, from your pocket.
- **It never pretends.** No position older than 8 seconds is shown. If the signal is lost, it says so, and says why.
- **Music and places** are one tap away, and two buttons stay over the map.
- **It ends by itself.** Half a minute after the car's power is gone, the connection closes, and nothing goes on using the battery.
- **Private.** The two apps that know your position have no access to the internet. No account, no ads, no analytics, no
  Google services.

| | |
|---|---|
| ![Home screen at night](docs/pictures/home-night-en.png) At night | ![Music screen with a cover, large buttons, and bars for volume and brightness](docs/pictures/music-en.png) Music |
| ![Radio screen with six stations as large tiles](docs/pictures/radio-en.png) Radio, optional | ![All places, apps and settings as large tiles](docs/pictures/everything-en.png) "All" |

![Organic Maps with the car's position, and the deck's two buttons at the bottom right](docs/pictures/map.png)

*The map: Organic Maps, map data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors. The two buttons at the
bottom right belong to the deck.*

**Where the pictures come from:** none is a photo of a real tablet. The screens are drawn by the app's own code on a computer,
and the map is from an Android 10 emulator that plays a made-up drive through the real Istanbul. On the screens, the places, songs, artists, stations and covers are
invented. [How to make them again](docs/pictures/README.md).

## The three apps

| | App | Installed on | Needs |
|---|---|---|---|
| <img src="docs/pictures/icon-phone.svg" width="48" alt=""> | **BT GPS Phone** sends the position | phone | Android 12 or later |
| <img src="docs/pictures/icon-deck.svg" width="48" alt=""> | **BT GPS Tablet** receives it and feeds the map | tablet | Android 10 or later, landscape |
| <img src="docs/pictures/icon-radio.svg" width="48" alt=""> | **BT GPS Radio** plays internet radio, optional | tablet | Android 10 or later, and internet |

They speak Turkish on a device that is set to Turkish, and English on every other.

## What has been tried, and what has not

| | |
|---|---|
| **On real devices** (a Huawei MatePad T8 with Android 10 and a Poco X7 Pro) | The phone wakes up in the pocket and connects, the tablet accepts the position, and Organic Maps shows it. The two buttons stand in the right place over the map. |
| **On emulators only** | Android 10 without and Android 15 with Google services: Organic Maps follows a replayed drive. |
| **On a computer only** | Other screen sizes, the radio, the instructions for each brand, and the icons. |
| **Not yet** | The full test in a moving car: tunnels, heat, the voice over the car's speakers. Any other tablet or phone. |

The open points are in the [checklist](docs/DEVICE_CHECKLIST.md). If you try it on another tablet, please open an issue and say how it went.

## Install

**There is no release yet.** It comes after the test in the car. Until then there are only debug builds: open the latest
[CI run](https://github.com/order-afk/bt-gps-deck/actions/workflows/ci.yml) (you have to be signed in to GitHub), download `debug-apks`, and
install

1. `phone-debug.apk` on the phone,
2. `deck-debug.apk` on the tablet, and `radio-debug.apk` too if you want the radio,
3. Organic Maps on the tablet, and in it the maps you need.

Then pair the two devices in the Bluetooth settings, open both apps, and go through their setup. It names each thing that is missing.

- **A newer build goes over the old one.** Do not uninstall first, as that also removes the permissions and settings.
- **A release does not install over a debug build**, as the two are signed with different keys. Remove the debug app first, on the phone
  and on the tablet. **That also removes its permissions and settings**: the chosen phone, the saved places, the stations and the choice as
  mock location app. Write down your places before, and go through the setup again after.
- Take all three apps from the same place. The deck knows its radio by the key, so a release and a debug build do not work together.

**Set everything up before you drive.** Behind the wheel, leave the tablet to a passenger or alone.

## The radio

With BT GPS Radio installed the deck has a "Radio" with large tiles, unless another radio app was chosen. A few Turkish stations are
there from the start. Before the drive, search, add, sort and remove stations in the app itself. The list comes from
[Radio Browser](https://www.radio-browser.info), which counts how often a station is played.

- **It uses mobile data** when the tablet is online through the phone: about 29 MB per hour at 64 kbit/s and 58 MB at 128. The app
  shows this for each station.
- **Plain http is allowed in the radio, and only there.** Many stations offer nothing else. Whoever runs the network can then see
  and change what is played. The search itself always uses https.

## For developers

| Module | What it is |
|---|---|
| `:phone` | `app.btgpsdeck.phone` |
| `:deck` | `app.btgpsdeck.deck` |
| `:radio` | `app.btgpsdeck.radio`, the only one with `INTERNET` |
| `:core` | shared rules and wire format, pure Kotlin |

- Design: [`docs/superpowers/specs/2026-12-26-bt-gps-deck-design.md`](docs/superpowers/specs/2026-12-26-bt-gps-deck-design.md)
- Look and layout of the deck: [`docs/superpowers/specs/2026-12-30-horizon-design.md`](docs/superpowers/specs/2026-12-30-horizon-design.md)
- Plan and progress: [`docs/superpowers/plans/2026-12-26-bt-gps-deck.md`](docs/superpowers/plans/2026-12-26-bt-gps-deck.md)
- What comes next: [`docs/superpowers/plans/2026-12-30-every-tablet-roadmap.md`](docs/superpowers/plans/2026-12-30-every-tablet-roadmap.md)

### Try the deck without a phone

Debug builds of `:deck` can play a drive on an emulator or a tablet. It takes the place of the phone until
the app is stopped.

```bash
adb shell am start -n app.btgpsdeck.deck/.replay.ReplayActivity
```

The bundled `drive.csv` is made up: 200 seconds in Istanbul with a red light and a tunnel. To play another one, push it
to `/sdcard/Android/data/app.btgpsdeck.deck/files/drive.csv`.

### Build

Needs JDK 17 or later and an Android SDK in `ANDROID_HOME`.

```bash
./scripts/qa-gate.sh
```

This is what CI runs: unit tests, lint, all builds, and a check of the APKs: no `INTERNET` in `:phone` and
`:deck`, no location and no Bluetooth in `:radio`, and no Google Play services or Firebase in any of them. It also signs the release
builds with a key that it throws away, and checks that the debug key is refused.

After that, CI installs `deck-debug.apk` and the newest Organic Maps on two emulators, Android 10 without and Android 15 with
Google services, plays the bundled drive, and checks that Organic Maps follows it. With an emulator running and Organic Maps
downloaded from its [releases](https://github.com/organicmaps/organicmaps/releases) (`*-web-release.apk`):

```bash
./scripts/emulator-check.py deck/build/outputs/apk/debug/deck-debug.apk organicmaps.apk emulator
```

Debug builds are signed with the committed `keystore/debug.keystore`, which is what lets them install over each
other. It protects nothing and must never sign a release.

### Make a release

Not before the test in the car has passed.

On GitHub: Actions > Release > Run workflow > **Run workflow**. It takes the next version by itself (0.1, 0.2, ...), runs the whole gate,
signs all three apps with the one release key, and publishes them with the tag. Two fields are optional: a version of your own, and "draft",
which publishes nothing until somebody opens the draft and presses "Publish release".

Once before the first release, the owner runs `scripts/setup-release-key.sh` on their own computer. It makes the key and stores it on GitHub.

The key is not in the repository. It has the alias `bt-gps-deck` and is stored, with its password, in the secrets `RELEASE_KEYSTORE_BASE64` and
`RELEASE_KEYSTORE_PASSWORD` of the environment `release`, which only `main` may use. The steps that build never see it. **If the key
is lost, no update can be installed over a release any more**, so its owner keeps two copies elsewhere.

## License

Copyright (C) 2026 order-afk

`GPL-3.0-or-later`: GNU General Public License v3.0 or any later version. The full text is in [`LICENSE`](LICENSE).
