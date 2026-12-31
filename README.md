**English** | [Türkçe](README.tr.md)

<p>
  <img src="docs/pictures/icon-deck.svg" width="72" height="72" alt="BT GPS Tablet icon">
</p>

# bt-gps-deck

Turns a GPS-less, Wi-Fi-only Android tablet into an offline in-car navigation screen by forwarding your phone's GPS over Bluetooth to [Organic Maps](https://organicmaps.app).

**[Download latest release (APKs + SHA256SUMS)](https://github.com/order-afk/bt-gps-deck/releases/latest)**

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/pictures/home-night-en.png">
  <source media="(prefers-color-scheme: light)" srcset="docs/pictures/home-day-en.png">
  <img alt="BT GPS Tablet Horizon home screen showing live status, speed, clock, map button, saved places, music controls, and All button" src="docs/pictures/home-day-en.png" width="840">
</picture>

[![Latest release](https://img.shields.io/github/v/release/order-afk/bt-gps-deck)](https://github.com/order-afk/bt-gps-deck/releases/latest)
[![License: GPL-3.0-or-later](https://img.shields.io/badge/license-GPL--3.0--or--later-blue)](LICENSE)
[![CI](https://github.com/order-afk/bt-gps-deck/actions/workflows/ci.yml/badge.svg)](https://github.com/order-afk/bt-gps-deck/actions/workflows/ci.yml)
[![Android](https://img.shields.io/badge/Android-10%2B%20tablet%20%7C%2012%2B%20phone-3DDC84)](https://github.com/order-afk/bt-gps-deck/releases/latest)

## Why

Many affordable Android tablets have a good screen but no GPS chip, so navigation apps cannot follow your car. Your phone already has a GPS receiver. **bt-gps-deck** connects the two directly over Bluetooth—with **no internet required for GPS or navigation**—and adds a large-button landscape home screen designed to be read at a glance in a car.

| App | Role & requirements |
| --- | --- |
| <img src="docs/pictures/icon-phone.svg" width="32" height="32" alt=""> **BT GPS Phone** (`bt-gps-phone`) | Sends GPS from your phone over Bluetooth. Android 12+ (minSdk 31). No `INTERNET` permission. |
| <img src="docs/pictures/icon-deck.svg" width="32" height="32" alt=""> **BT GPS Tablet** (`bt-gps-deck`) | Receives GPS on the tablet, feeds Organic Maps, and provides the Horizon home screen. Android 10+ (minSdk 29), landscape. No `INTERNET` permission. |
| <img src="docs/pictures/icon-radio.svg" width="32" height="32" alt=""> **BT GPS Radio** (`bt-gps-radio`, optional) | Streams internet radio into the deck. Android 10+ (minSdk 29), requires internet. No location or Bluetooth permissions. |

All three apps automatically switch to Turkish on devices set to Turkish and English on all other languages.

## Screenshots

> All app screenshots and the map replay below use **synthetic sample data** from [`deck/src/debug/assets/drive.csv`](deck/src/debug/assets/drive.csv) (a made-up Istanbul route). Place names, songs, artists, radio stations, and cover art are invented. No real tablet photos or personal locations are used. See [how they are generated](docs/pictures/README.md).

| Screen | Preview (adapts to light/dark theme) |
| --- | --- |
| **Music** — cover art colors, large playback controls, volume & brightness bars | <picture><source media="(prefers-color-scheme: dark)" srcset="docs/pictures/music-night-en.png"><source media="(prefers-color-scheme: light)" srcset="docs/pictures/music-day-en.png"><img alt="BT GPS Tablet music screen with invented album art, playback controls, and volume/brightness bars" src="docs/pictures/music-day-en.png" width="420"></picture> |
| **Radio** (optional) — six large station tiles with playback controls | <picture><source media="(prefers-color-scheme: dark)" srcset="docs/pictures/radio-night-en.png"><source media="(prefers-color-scheme: light)" srcset="docs/pictures/radio-day-en.png"><img alt="BT GPS Tablet radio screen showing six large station tiles" src="docs/pictures/radio-day-en.png" width="420"></picture> |
| **All** — saved places, music, radio, apps, setup checklist, and settings | <picture><source media="(prefers-color-scheme: dark)" srcset="docs/pictures/everything-night-en.png"><source media="(prefers-color-scheme: light)" srcset="docs/pictures/everything-day-en.png"><img alt="BT GPS Tablet All screen showing saved places, music, radio, apps, setup, and tablet settings tiles" src="docs/pictures/everything-day-en.png" width="420"></picture> |
| **BT GPS Phone** — one-time setup and ready status *(uses a single dark screen)* | <img alt="BT GPS Phone ready status screen showing generic background-keep-alive instructions" src="docs/pictures/phone-en.png" width="220"> |

![Organic Maps following the synthetic drive.csv route with the deck's Home and Play/Pause overlay buttons at bottom right](docs/pictures/map.png)

*Map: Organic Maps, map data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors. The two buttons at the bottom right belong to BT GPS Tablet.*

## Features

- **Automatic Bluetooth wake-up:** Open BT GPS Tablet and your phone starts sending via Bluetooth RFCOMM and Companion Device Presence. *Limitation:* OEM battery managers (HyperOS, EMUI, Samsung, Lenovo) kill background apps unless you enable autostart and unrestricted battery once in system settings.
- **Fresh-only GPS, never faked:** Warns after 3 s without a new fix, drops and never shows or publishes positions older than 8 s, and never invents speed or bearing. *Limitation:* In tunnels or when phone GPS drops, the map holds still until a fresh fix arrives.
- **Offline navigation with Organic Maps:** One-tap place tiles open Organic Maps at the saved coordinates, and two optional landscape buttons float over the map (Home / Play-Pause). *Limitations:* Route handover takes **two taps** inside Organic Maps ("Route to", then "Start"); offline Turkish voice guidance uses **eSpeak NG** from F-Droid; the overlay buttons hide automatically when the tablet is rotated upright.
- **Horizon day/dusk/night dashboard & media:** Adapts colors to sun elevation (day, dusk, night) with touch targets at least 56 dp tall, plus music controls and a brightness bar. *Limitations:* Showing song title, artist, and cover art requires optional Notification Access (notifications themselves are never read); the brightness bar requires optional "Modify system settings" (`WRITE_SETTINGS`) permission.
- **Optional internet radio (`bt-gps-radio`):** Large station tiles, search powered by [Radio Browser](https://www.radio-browser.info), and automatic pause when offline or on audio focus loss. *Limitations:* Uses mobile data when tethered (~29 MB/h at 64 kbit/s, ~58 MB/h at 128 kbit/s, shown per station); allows cleartext `http://` audio streams because many stations offer nothing else (search always uses HTTPS); Radio Browser counts station play clicks. True FM radio requires a built-in FM app from the tablet's maker.
- **Auto-shutdown & heat warning:** Closes the bridge 30 s after car power disconnects (with a "Stay on" button) and warns when battery temperature reaches 45 °C. *Limitation:* The warning only works while active—never leave a tablet inside a hot parked car.
- **Strict privacy & permission boundaries:** `:phone` and `:deck` declare **zero `INTERNET` permission**. Optional `:radio` intentionally declares `INTERNET` with **zero location and zero Bluetooth permissions**. Zero Google Play services, Firebase, ads, analytics, or accounts—enforced automatically on every APK in CI.

| Testing level | What was verified |
| --- | --- |
| **Real hardware** (Huawei MatePad T8 / Android 10 & Poco X7 Pro) | Pocket wake-up, Bluetooth GPS bridge, Organic Maps live tracking, and map overlay button placement. |
| **Android emulators** (CI: API 29 no-GMS & API 35 GMS) | Organic Maps follows the replayed `drive.csv` route end-to-end; radio discovery, local playback, audio focus, and overlay controls. |
| **Open checklist** ([`docs/DEVICE_CHECKLIST.md`](docs/DEVICE_CHECKLIST.md)) | Full moving-car road test (tunnels, heat, AUX voice over speakers), real radio stations/mobile data, and other tablet/phone models. |

## Installation

1. **Download the release:** Open [GitHub Releases](https://github.com/order-afk/bt-gps-deck/releases/latest) and download `bt-gps-phone-*.apk`, `bt-gps-deck-*.apk`, optional `bt-gps-radio-*.apk`, and `SHA256SUMS`.
2. **Verify checksums** (recommended):
   ```bash
   sha256sum -c SHA256SUMS
   ```
3. **Install the APKs:** Install `bt-gps-phone-*.apk` on your phone, `bt-gps-deck-*.apk` on your tablet, and (if desired) `bt-gps-radio-*.apk` on the tablet.
   - Always take all three APKs from the **same release**. BT GPS Tablet verifies BT GPS Radio by signing key, so release and debug builds cannot be mixed.
   - **Upgrading from a debug build?** Signed releases cannot install over CI debug builds because the keys differ. Write down your saved places and radio stations first, uninstall the debug apps, then install the release APKs and repeat setup.
   - Newer releases install directly over older releases without uninstalling.
4. **Install [Organic Maps](https://organicmaps.app)** on the tablet and download the offline regional maps you need inside it.
5. **Install offline voice (eSpeak NG):** For Turkish (or other languages unsupported by your tablet's default engine), install **eSpeak NG** (`com.reecedunn.espeak`) from F-Droid, set it as the default speech engine in Android settings, then restart Organic Maps and enable **Voice Instructions** and your voice language.
6. **Pair and finish setup:** Pair the phone and tablet in Bluetooth settings. On the tablet, enable **Developer options** (tap *Build number* seven times) and set **Select mock location app** to **BT GPS Tablet**. Enable Location on both devices, open both apps, and follow every in-app setup step (including brand-specific autostart and battery settings).
7. **Start before driving:** Open **BT GPS Tablet** before Organic Maps (Organic Maps checks for a location provider when it starts). Complete all setup while parked.

## FAQ

**Does GPS and navigation work without internet?**
Yes. Neither BT GPS Phone nor BT GPS Tablet has `INTERNET` permission, and Organic Maps uses downloaded offline maps. Only optional BT GPS Radio needs internet.

**Why does BT GPS Tablet ask for Notification Access?**
Only if you want song titles, artists, and album covers on the home and music screens. Android restricts active media session metadata behind that permission; the app never reads notifications. Basic play/pause/skip buttons work without it.

**The accessibility/overlay/notification switch is greyed out on Android 13+.**
Tap the locked switch once and dismiss the warning, then open *App info* → three dots (top right) → **Allow restricted settings**, and try the switch again.

**Why does starting a route take two taps in Organic Maps?**
BT GPS Tablet opens the saved place via a standard `geo:` link so Organic Maps routes from your live position. Organic Maps then asks you to confirm the destination ("Route to") and press "Start".

**Why won't the release APK install over my existing debug APK?**
Debug and release builds are signed with different keys. Back up your saved places and stations, uninstall the debug apps on both devices, install the release APKs from the same release, and re-run setup.

## Development

| Module | Purpose |
| --- | --- |
| `:phone` | `app.btgpsdeck.phone` — Bluetooth GPS sender (Android 12+, no `INTERNET`) |
| `:deck` | `app.btgpsdeck.deck` — Tablet receiver, mock GPS sink, Horizon UI (Android 10+, no `INTERNET`) |
| `:radio` | `app.btgpsdeck.radio` — Optional Media3 internet radio (`INTERNET`, no location/Bluetooth) |
| `:core` | Pure Kotlin protocol, framing, daylight, signal, park, and heat rules |

- Architecture & design specs: [`docs/superpowers/specs/2026-12-26-bt-gps-deck-design.md`](docs/superpowers/specs/2026-12-26-bt-gps-deck-design.md) and [`docs/superpowers/specs/2026-12-30-horizon-design.md`](docs/superpowers/specs/2026-12-30-horizon-design.md)
- Roadmap: [`docs/superpowers/plans/2026-12-30-every-tablet-roadmap.md`](docs/superpowers/plans/2026-12-30-every-tablet-roadmap.md)

### Build & QA Gate

Requires JDK 17+ and an Android SDK in `ANDROID_HOME`.

```bash
./scripts/qa-gate.sh
```

This runs unit tests, lint, debug/release builds, verifies APK permissions and absence of Google Play services / Firebase dex classes, checks throwaway release signing, and rejects the committed `keystore/debug.keystore` for releases.

### Replay a Synthetic Drive Without a Phone

```bash
adb shell am start -n app.btgpsdeck.deck/.replay.ReplayActivity
```

Debug builds replay `deck/src/debug/assets/drive.csv` (200 seconds in Istanbul with a red light and tunnel).

### Regenerate README Screenshots

```bash
BT_GPS_DECK_IMAGES="$PWD/docs/pictures" ./scripts/readme-pictures.sh
```

Both `ReadmePicturesTest` (`:deck`) and `PhoneReadmePicturesTest` (`:phone`) are skipped by default unless `BT_GPS_DECK_IMAGES` is set, so normal `./gradlew test` and `./scripts/qa-gate.sh` runs never overwrite images. The script also refreshes SVG app icons, optimizes `map.png` under 300 KB, and verifies the 300 KB per-file / 2 MB total budgets.

### Emulator Check & Releases

CI runs [`scripts/emulator-check.py`](scripts/emulator-check.py) on API 29 (no Google services) and API 35 (with Google services) using the latest Organic Maps web APK. Maintainers publish signed releases via **Actions → Release → Run workflow** on `main` (see [`.github/workflows/release.yml`](.github/workflows/release.yml)). The release key lives only in GitHub Environment secrets (`release`) and is never committed.

## Help & Contributing

- **Testing on another tablet or phone?** Walk through [`docs/DEVICE_CHECKLIST.md`](docs/DEVICE_CHECKLIST.md) and open a [GitHub Issue](https://github.com/order-afk/bt-gps-deck/issues) with your device model, Android version, and results.
- **Reporting a bug:** Use **Share the logs** inside both apps (**All → Setup** on the tablet). Logs contain timing, drop reasons, and wake-up triggers—never GPS coordinates.

## Legal & Safety Notice

Set up everything and pick your destination **before driving**. Do not operate the tablet while behind the wheel—leave it to a passenger or leave it alone. Mount the tablet so it never blocks the road view, airbags, or vehicle controls, and obey local traffic laws. **Never leave the tablet in a hot parked car**; heat can damage the battery and cause swelling or fire. This software is provided as-is without warranty of any kind.

## License

Copyright (C) 2026 order-afk

Licensed under `GPL-3.0-or-later` (GNU General Public License v3.0 or any later version). See [`LICENSE`](LICENSE).
