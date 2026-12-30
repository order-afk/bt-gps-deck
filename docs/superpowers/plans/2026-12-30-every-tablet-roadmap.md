# Every tablet without GPS: roadmap

Date: 2026-12-30. Emir wants the deck to be for every Android tablet without a GPS chip, and not for his MatePad T8 alone. This
is the order of work, with a model and an effort for each phase. A phase gets its own plan when its turn comes.

## Goal and limits

- **In:** tablets with Android 10 or later in landscape, of any brand, with or without Google services. Phones with Android 12
  or later, as today.
- **Out:** older Android, upright screens, other map apps, more than one tablet at a time.
- Everything in `CLAUDE.md` stays: no `INTERNET`, no Google services in our apps, no position older than 8 s, nothing outlives
  the drive. The T8 stays the tablet that every phase must keep working on.
- Nobody can try every tablet. "Supported" means: passes on the emulators of Phase 6. The README names the tablets on which
  somebody has really used it.

## What was found on 2026-12-30

- **Screens: fine already.** The picture tests of the driving screens also pass at 7 inch 1024x600, 4:3, 10 inch 1280x800 dp and
  a small 731x411 dp. On 4:3 the music screen leaves an empty strip.
- **Newer Android: not ready to tell.** Of the deck's 164 tests, 31 fail on API 33 and on 35. The tests never grant the Bluetooth
  permission that Android 12 introduced, which explains many of them. Whether the app has faults of its own there is unknown.
- **Google tablets: the largest risk.** Organic Maps from its own site and from Google Play takes the position from Google Play
  services when they are there (`LocationProviderFactory`), not from the `gps` provider that the deck feeds. The build from
  F-Droid does not. Organic Maps has a switch for it, "Google Play Konum Hizmetleri".
- **Android 13 and later** lock notification access for an app that was installed from a file, and Android 15 also locks
  "display over other apps", until the user picks "Allow restricted settings" in the app info. The setup does not know that.
- **Words:** the setup speaks of EMUI, the phone app of HyperOS, and both apps know Turkish only.

## Phases

| Phase | Work | Model | Effort |
|---|---|---|---|
| 5 | Car test by Emir (sections 6 to 10 of the checklist), and fixes for what it finds | Opus 5.6 | high |
| 6 | Newer Android and Google tablets | Opus 5.6 | high |
| 7 | Screens and buttons on other sizes | Opus 5.6 | medium |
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

### Phase 7: screens and buttons on other sizes

- Picture tests at the four sizes above, in every scene and light. No empty strip on 4:3. Every touch target at least 56 dp on the
  smallest one.
- The two buttons over the map cover nothing of Organic Maps in its layouts for wide and for low screens.

### Phase 8: setup by brand, and English

- Instructions against background kills for Huawei, Samsung, Xiaomi, Lenovo and a general one, in both apps. The brand is read
  from the device. Take the names of the menus from the makers' own pages.
- English and Turkish in both apps. The voice in the setup is the one of the tablet's language.

### Phase 9: icon, README, signed release

- An icon for each app, in the look of Horizon.
- README in Turkish and English with pictures from the tablet.
- A signed release on GitHub. Emir creates the key and keeps it; it never enters the repository or a chat. F-Droid can follow.

### Phase 10: review and a second tablet

- A session that wrote none of it reviews both apps, at most 2 rounds.
- The whole checklist once on a tablet of another brand, by Emir or somebody he trusts.

## To start a phase

Open a new session on this repository, set the model and the effort, and send:

```text
Read CLAUDE.md and docs/superpowers/plans/2026-12-30-every-tablet-roadmap.md. Do Phase 6 only, then open a pull request.
```

For Phase 5, attach the logs of both devices and say what happened on the road.
