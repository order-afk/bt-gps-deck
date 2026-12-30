# Every tablet without GPS: roadmap

Date: 2026-12-30. Emir wants the deck to be for every Android tablet without a GPS chip, and not for his MatePad T8 alone. This
is the order of work, with a model and an effort for each phase. A phase gets its own plan when its turn comes.

## Goal and limits

- **In:** tablets with Android 10 or later in landscape, of any brand, with or without Google services. Phones with Android 12
  or later, as today.
- **Out:** older Android, upright screens, other map apps, more than one tablet at a time.
- Everything in `CLAUDE.md` stays: no `INTERNET` except in `:radio`, no Google services in our apps, no position older than 8 s, nothing outlives
  the drive. The T8 stays the tablet that every phase must keep working on.
- Nobody can try every tablet. "Supported" means: passes on the emulators of Phase 6. The README names the tablets on which
  somebody has really used it.

## What was found on 2026-12-30

- **Screens: fine already.** The picture tests of the driving screens also pass at 7 inch 1024x600, 4:3, 10 inch 1280x800 dp and
  a small 731x411 dp. On 4:3 the music screen leaves an empty strip. *(Settled in Phase 7.)*
- **Newer Android: not ready to tell.** *(Settled in Phase 6: only the tests were at fault.)* Of the deck's 164 tests, 31 fail on API 33 and on 35. The tests never grant the Bluetooth
  permission that Android 12 introduced, which explains many of them. Whether the app has faults of its own there is unknown.
- **Google tablets: the largest risk.** *(Settled in Phase 6: it works. See below.)* Organic Maps from its own site and from Google Play takes the position from Google Play
  services when they are there (`LocationProviderFactory`), not from the `gps` provider that the deck feeds. The build from
  F-Droid does not. Organic Maps has a switch for it, "Google Play Konum Hizmetleri".
- **Android 13 and later** lock notification access for an app that was installed from a file, and Android 15 also locks
  "display over other apps", until the user picks "Allow restricted settings" in the app info. The setup does not know that.
- **Words:** the setup speaks of EMUI, the phone app of HyperOS, and both apps know Turkish only. *(Settled in Phase 8, for all
  three apps.)*

## Phases

| Phase | Work | Model | Effort |
|---|---|---|---|
| 5 | Car test by Emir (sections 6 to 10 of the checklist), and fixes for what it finds | Opus 5.6 | high |
| 6 | Newer Android and Google tablets | Opus 5.6 | high |
| 7 | Screens and buttons on other sizes | Opus 5.6 | medium |
| Radio 1 | A radio app of the driver's choice, next to the music | Opus 5.6 | not set |
| Radio 2 | An internet radio of our own, `:radio` | Opus 5.6 | not set |
| 8 | Setup by brand, and English | Sonnet 5.6 | medium |
| 9 | Icon, README, signed release | Opus 5.6 | medium |
| 10 | Review by a fresh session, trial on a second tablet | Opus 5.6 | high |

Why these: medium is the default and enough for work with a clear scope. High is for phases where the edge cases are the work.
Phase 8 is mostly words with a clear list, so the cheaper model does. Fable 5.2 is for the hardest and longest runs, and nothing
here is one. Try it only if Phase 6 gets stuck on the position in Organic Maps.

Phase 5 comes first: a fault in the bridge on the road would be a fault on every tablet. Phase 6 may start while the car test
waits for a drive.

### Phase 6: newer Android and Google tablets

- The deck's tests run on API 29, 31, 33 and 35, and pass on each.
- CI starts the debug build with the replayed drive on emulators: API 29 without Google, API 35 with Google services. Organic Maps
  from its own site has to show the replayed position there. **Do this first.** If it does not, compare two ways before building
  one: explain the switch in the setup, or ask for the F-Droid build.
- The setup explains "Allow restricted settings" where Android has it.

**Done on 2026-12-30.** What came out of it, all on emulators and none of it on a real tablet:

- **The switch in Organic Maps can stay as it is, and nobody needs the F-Droid build.** On API 35 with Google services,
  Organic Maps 2026.12.23 from its own site asks Google's fused provider. That listens to the `gps` provider that the deck
  feeds, and passes every position on unchanged. In the tunnel of the replay it stays silent, as it should. So neither of the
  two ways was built. If Google's provider ever says nothing, Organic Maps goes over to Android's own by itself, at least in that
  release (`LocationHelper.onFusedLocationFailure`).
- **CI checks it on every pull request**, on API 29 without and API 35 with Google services: `scripts/emulator-check.py`. It
  reads the position from the page "My Position" of Organic Maps. It takes the newest Organic Maps, so a red check can also
  mean that Organic Maps has changed or that its map server did not answer.
- **The 31 failures were the tests' own.** 29 never granted `BLUETOOTH_CONNECT`, and two more failed only after those. The
  tests now run on API 29, 31, 33 and 35.
- **The lock is on notification access from Android 13 on, and on the buttons over the map from Android 15 on.** The brightness
  is free. The menu that lifts the lock is not there until the locked switch was tapped once, and an app cannot read whether
  it is locked. So the setup explains both steps wherever that Android can have the lock.
- **The first releases of Android 13 have the lock, but not the menu.** It is missing in the emulator with API 33 and in the source
  of `android-13.0.0_r1` to `r11`, and there from `r16` on. The setup then says to
  update the tablet. On API 34 (notification access) and API 35 (both) the way it explains was walked to the end, and the
  permission could be given.
- The service came back after a kill on API 35, with and without the battery exemption. The home button over the map works there.

### Phase 7: screens and buttons on other sizes

- Picture tests at the four sizes above, in every scene and light. No empty strip on 4:3. Every touch target at least 56 dp on the
  smallest one.
- The two buttons over the map cover nothing of Organic Maps in its layouts for wide and for low screens.

**Done on 2026-12-30.** What came out of it, all on the JVM and from the source of Organic Maps, none of it on a real tablet or
an emulator:

- The picture tests run at the four sizes, in every scene and light. The buttons over the map are tested at the same sizes.
- **On a screen of exactly 1280x800 px the word "Uygulamalar" broke in "Tümü".** The T8 has that size. The test for it was one
  pixel smaller and did not see it.
- The strip on 4:3 is gone, and the sun no longer floats in front of the mountains there.
- Every touch target has at least 56 dp on the small screen. The narrowest ones have 61.
- The two buttons keep clear of everything that Organic Maps has on its map, on every size. On large tablets they moved 8 dp to
  the left. They do lie over the right end of its menu and its choice of layers while one of those is open, on the T8 too. The
  numbers are in the [design](../specs/2026-12-30-horizon-design.md), "As built for other sizes".

### Radio 1: a radio app next to the music

Every car has a radio, so the deck gets a "Radyo" next to "Müzik". Android gives the FM tuner to system apps only. Real FM is
therefore possible only through the FM app of the tablet's maker, and that one has to be selectable even if it can only be opened.

- "Radyo uygulamasını seç" in the setup works like the choice of the music app. The two choices are independent.
- The radio screen offers what the chosen app allows, and never more: its stations as large tiles if it lets us browse them,
  or else play, pause, next and previous by media keys, or else one button that opens it. It never says "playing" when that
  cannot be known, as a tuner in hardware may be invisible to Android.
- Music and radio share one place. The card on the home screen and the buttons over the map follow the source that was started
  last. Without a chosen radio app everything stays as it is.

**Done on 2026-12-30**, on the JVM only and with no real radio app. What came out of it:

- **Transistor lets an unknown app see its stations and start one** (4.3.11, read in its source). Apps that keep the defaults of
  Media3 show the list but drop the start without notification access. The screen says so.
- Which FM app the T8 has, and what it allows, is open. The checklist asks for it.
- The rest is in the [design](../specs/2026-12-30-horizon-design.md), "As built: the radio".

### Radio 2: an internet radio of our own

The radio has to work on every tablet, so it comes over the internet. The app that knows the position stays without internet.
The radio is therefore a third app, `:radio`, which the deck plays like any other radio app, only better.

- It is the only app with `INTERNET`, and it asks for no location and no Bluetooth. The gate checks both.
- The deck knows it by its signature, needs no notification access for it, and uses it if nothing else was chosen.
- Stations are searched, added, sorted and removed in its own screen, before the drive. They come from Radio Browser.
- After a pause it plays live. Without a network, or with a dead station, it says which, and goes on by itself.
- It is paused when the bridge ends, and gone within a minute after a pause.
- **Out:** recording, podcasts, song recognition, a tuner over USB.

**Done on 2026-12-30**, on the JVM only, with a fake stream. What came out of it:

- **Stations from the start:** TRT FM, Best FM, Alem FM, Kiss Türk and TRT Radyo 1. On 2026-12-30 at 16:33 UTC each answered and
  sent sound. All five have https and about 128 kbit/s. Kral FM and Radyo 7 could not be checked from there, Power Türk did not
  answer at its address, so all three are left to the search.
- Deck and radio have not met on a device or an emulator yet. The checklist starts with that.
- **Phase 9 has to sign the deck and the radio with the same key**, or the deck does not know its radio.
- The rest is in the [design](../specs/2026-12-30-horizon-design.md), "As built: the own radio".

### Phase 8: setup by brand, and English

- Instructions against background kills for Huawei, Samsung, Xiaomi, Lenovo and a general one, in all three apps: in
  `:phone` for the phone, and in `:deck` and `:radio` for the tablet. The brand is read from the device. Take the names of the
  menus from the makers' own pages.
- English and Turkish in all three apps. Names of radio stations are not translated. The voice in the setup is the one of the
  tablet's language.

**Done on 2026-12-30**, on the JVM only, on no emulator or device:

- English is what a device in any language without texts of its own gets. Turkish is in `values-tr`. The deck's picture tests
  draw every scene in both languages at all six sizes.
- The voice is asked for in the tablet's own language, also on one that sees the English texts. Capitals on the covers and the
  order of the apps follow that language too.
- The brand is read by `makerOf` in `:core`. An older Honor counts as Huawei, a newer one gets the general words.
- **Where the menu names come from**, as read through a web search on 2026-12-30, because the makers' sites could not be
  opened from the session: Huawei consumer support ("Unable to run background apps", in English and Turkish), Samsung support
  on sleeping apps (US, and Türkiye for "Hiç oto. uykuya geçirilmeyen uygulamalar"), Xiaomi support (autostart in English and
  Turkish, "No restrictions" from the pages of its wearables).
- **Not from a maker's own page:** Lenovo has none that names a setting. "Background app management" and the memory cleaner are
  from Lenovo's community forum, and their Turkish names are a description. Android's "Unrestricted" / "Kısıtlanmamış" is from
  Google's help. The words therefore say "if there is one".

### Phase 9: icon, README, signed release

- An icon for each app, in the look of Horizon.
- README in Turkish and English with pictures from the tablet.
- A signed release on GitHub. Emir creates the key and keeps it; it never enters the repository or a chat. F-Droid can follow.

**Prepared on 2026-12-30, not released.** The release waits for the car test of Phase 5.

- The icons are drawn from the look of the deck: [design](../specs/2026-12-30-horizon-design.md), "As built: the icons".
- The pictures are not from the tablet but from the app's code and an emulator, as Emir decided. How to make them again:
  [`docs/pictures/README.md`](../../pictures/README.md).
- `.github/workflows/release.yml` is started by hand on `main`. It signs all three apps with one key, and at most prepares a draft. Publishing,
  and with it the tag, is left to a person. The key is in an environment that only `main` may use, as any branch could read a
  secret of the repository. The signing itself is checked by the gate with a key that is thrown away. The workflow has not run yet:
  GitHub only offers it once it is on `main`, and the key does not exist.
- The numbers of the version are in `gradle.properties`, once for all three apps. They are still 1 and 0.1.
- A release does not install over a debug build. Section 12 of the checklist walks through the change.

### Phase 10: review and a second tablet

- A session that wrote none of it reviews both apps, at most 2 rounds.
- The whole checklist once on a tablet of another brand, by Emir or somebody he trusts.

**Review done on 2026-12-30**, on the JVM and on API 29 and API 35 emulators; **the second-tablet trial remains open for Emir.**

- Fixed confirmed faults across `:phone`, `:deck`, `:radio`, `scripts/sign-release.sh`, and `.github/workflows/release.yml` (one round):
  - `:phone`: avoided swallowing a wake-up intent that arrives while `Sender.run()` is unwinding after a timeout or disconnect.
  - `:deck`: guarded `DeckLinkService` foreground start against `SecurityException` and `IllegalStateException`, kept its wake lock non-reference-counted, re-queried `:radio` on return while silently reconnecting without notification access, and released `MediaBrowser` if `connect()` is cancelled.
  - `:radio`: removed the Media3 session synchronously in `RadioService.close()` before releasing it, honored `startInForegroundRequired` on API 31–32 before `hasPlayed` is set, and avoided updating `chosen` in `RadioPlayer.turnTo()` when audio focus is refused.
  - Release signing: staged APKs and `SHA256SUMS` atomically in `scripts/sign-release.sh` with post-sign `zipalign -c -P 16 4` and empty-value guards, and decoded `KEYSTORE_BASE64` via `printf` + whitespace stripping in `.github/workflows/release.yml`.
- Extended `scripts/emulator-check.py` and `.github/workflows/ci.yml` to run `:deck` and `:radio` together on API 29 and API 35 emulators (discovery without notification access, starter stations, local fake MP3 streams, `Next`/`Pause`/`Play`, Home card, overlay pause/resume over Organic Maps, and `GAIN` audio focus with `PAUSES_ON_DUCKABLE_LOSS`). Real internet streams, Organic Maps voice guidance over `:radio`, EMUI/HyperOS survival, and the second-tablet trial remain for Emir.

## To start a phase

Open a new session on this repository, set the model and the effort, and send:

```text
Read CLAUDE.md and docs/superpowers/plans/2026-12-30-every-tablet-roadmap.md. Do Phase 6 only, then open a pull request.
```

For Phase 5, attach the logs of both devices and say what happened on the road.
