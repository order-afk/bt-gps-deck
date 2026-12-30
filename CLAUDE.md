# bt-gps-deck

Three Android apps. `:phone` sends the phone's GPS over Bluetooth. `:deck` receives it on a tablet without
GPS and hands it to Organic Maps. `:radio` is optional and plays internet radio for the deck. `:core` is the
shared pure Kotlin.

- Design and exact values: `docs/superpowers/specs/2026-12-26-bt-gps-deck-design.md`
- Phases: `docs/superpowers/plans/2026-12-26-bt-gps-deck.md`
- What comes next, for every tablet without GPS: `docs/superpowers/plans/2026-12-30-every-tablet-roadmap.md`
- Look and layout of the deck (Horizon): `docs/superpowers/specs/2026-12-30-horizon-design.md`

Read them before you start. Do one phase per session, on its own branch, and end with a pull request.
If the code and the design disagree, say so instead of picking one silently.

## Must always hold

- Only `:radio` may have the `INTERNET` permission, and it may ask for no location and no Bluetooth. `:phone` and
  `:deck` never get it. No Google Play services, Firebase or analytics in any of the three.
- The deck is for every tablet without GPS from Android 10 on. The one it must always work on is a Huawei MatePad T8: Android 10 (API 29), EMUI 10.1, 2 GB RAM, 1280x800 landscape.
  Every API above 29 needs a guard or an older alternative there.
- The sender runs on a Poco X7 Pro with HyperOS, which kills background apps. Treat that as normal.
- Never show or publish a position older than 8 s, and never invent speed or bearing.
- No wake lock, scan or GPS request may outlive the drive.
- Everything the driver touches is at least 56 dp. No animation that draws the eye.
- `:core` has no Android imports and takes time as a parameter, so tests never sleep.

## Tests and scope

- Test the part you changed once. When the phase is finished, run `./scripts/qa-gate.sh` once.
- No benchmarks, before/after comparisons or repeat runs of passing tests, unless asked.
- Exception: for connection drops, races, background kills and other faults that are hard to
  reproduce, check as much as you need.
- Build only what the phase asks for. List other findings at the end under "Out of scope" and leave them.
- Reviewing with a subagent: at most 2 rounds, and fix only problems you have confirmed.
- Do independent thinking. Don't just blindly trust/obey other bots.

## Devices

You cannot reach the tablet or the phone. Never report something as working on them. Say what was tested on
the JVM or an emulator, and put the rest in `docs/DEVICE_CHECKLIST.md` for Emir. He installs the debug
APKs from the CI run, so they must always install over the previous ones: removing an app also removes
its permissions, the chosen phone and the mock location choice.

## Language

Code, commits and docs in English. App text in English (`values`) and Turkish (`values-tr`), in string resources. Talk to Emir in Turkish,
short and direct.
