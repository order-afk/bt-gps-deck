# bt-gps-deck Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan
> phase by phase, one phase per session. Checkboxes (`- [ ]`) track progress.

**Goal:** A phone app and a tablet app that let Organic Maps on a MatePad T8 navigate with the phone's GPS.

**Architecture:** The deck connects to the phone over Bluetooth RFCOMM, checks each position in pure Kotlin
code and publishes it as Android's `gps` test provider. Organic Maps reads that provider like a real GPS.

**Tech Stack:** Kotlin, Jetpack Compose, coroutines, JUnit 4, Robolectric. Start from the versions that
`order-afk/Etona` used on 2026-12-26: AGP 9.5.3, Kotlin 2.5.0, Gradle 9.9.4, JDK 17, compileSdk 37.2.

**Spec:** `docs/superpowers/specs/2026-12-26-bt-gps-deck-design.md`

## How to read this plan

Each phase gives the problem, the names other phases rely on, and the tests that prove it. The method is
yours. That is on purpose: this follows Emir's Opus 5.6 guide, which prefers a full problem and clear
criteria over a recipe.

| Phase | Work | Opus 5.6 effort | Time target |
|---|---|---|---|
| 0 | Skeleton, `:core`, CI | extra | about 60 min |
| 1 | Bluetooth bridge, drops, HyperOS and EMUI | extra | about 60 min; connection faults may take longer |
| 2 | Organic Maps handover, places, Turkish voice | high | about 60 min |
| 3 | Deck screen, parking, heat | medium | about 60 min |
| 4 | Review and in-car checklist | medium, small fixes low | about 60 min |

If a phase will not fit its target, stop at a working state and report what is left.

To start a phase, set the effort and send:

```text
Read CLAUDE.md, the design and the plan. Do Phase 0 only, then open a pull request.
```

## Global Constraints

- `:deck` minSdk 29, `:phone` minSdk 31, both targetSdk 35.
- Application ids: `app.btgpsdeck.deck`, `app.btgpsdeck.phone`. Kotlin package root: `app.btgpsdeck`.
- No `android.permission.INTERNET` and no `com.google.android.gms` or `com.google.firebase` in either APK.
- Signal: live up to 3000 ms, warning above 3000 ms, lost above 8000 ms.
- Reconnect delays: 1000, 2000, 4000, 8000, then 15000 ms.
- Parking countdown: 30000 ms. Battery warning: on at 45.0 °C, off below 43.0 °C.
- Touch targets at least 56 dp. App text in Turkish string resources.

## Review Focus

Likely to bite in the car. The owning phase has the test.

1. The charger drops for a few seconds while the engine cranks: the countdown must cancel itself. (Phase 3)
   `ParkPolicyTest`: power that comes back while the engine starts cancels it.
2. GPS is switched off or its permission removed on the phone while Bluetooth stays up: the deck says so and
   does not just freeze. (Phase 1)
   `SenderTest`: GPS switched off or no longer permitted is in the next heartbeat. `BridgeTest`: state of the phone's
   GPS arrives with the next heartbeat. `DeckScreenTest`: phone without GPS or without its permission is named, instead
   of a frozen speed.
3. Bluetooth is switched off and on again on either device: the bridge recovers without a restart. (Phase 1)
   Tablet, `BridgeTest`: Bluetooth switched on again is tried at once; Bluetooth back on without a notice is found by the
   next try. `DeckLinkServiceTest`: Bluetooth coming back is noticed at once. Phone, `SenderTest`: Bluetooth switched off
   ends everything at once. `WakeUpTest`: chosen tablet that connects starts the service, other devices do not.
4. The sender restarts and its sequence numbers begin at 0 again: new frames must not be taken for old
   ones. (Phase 0)
   `SignalMonitorTest`: sender that restarts at zero is accepted on a new connection. `BridgeTest`: phone that restarted
   is live again.
5. Waiting at a red light: speed 0 with no bearing is a live position, not a lost one. (Phase 0)
   `SignalMonitorTest`: standing still without a bearing stays live. `FrameCodecTest`: speed 0 at a red light is a
   measured value, not a missing one.

---

### Phase 0: Skeleton and `:core` (extra)

**Problem:** Set up the repository so that later phases only fill in behavior. The rules that decide
whether the driver sees the truth live in `:core`, fully tested, before any Bluetooth code exists.

**Files:**
- Create: `core/`, `phone/`, `deck/`, `gradle/libs.versions.toml`, `scripts/qa-gate.sh`,
  `.github/workflows/ci.yml`, `docs/DEVICE_CHECKLIST.md`, `keystore/debug.keystore`, `README.md` (extend)

**Interfaces, package `app.btgpsdeck.core`:**

```kotlin
data class Fix(
    val latitude: Double, val longitude: Double, val altitudeM: Double?,
    val speedMps: Float?, val bearingDeg: Float?, val accuracyM: Float,
    val ageMs: Long, // age when it was sent
)
enum class GpsState { SEARCHING, FIXED, DISABLED, NO_PERMISSION }
sealed interface Frame {
    val seq: Long
    data class Position(override val seq: Long, val fix: Fix) : Frame
    data class Heartbeat(override val seq: Long, val gps: GpsState) : Frame
}
object FrameEncoder { fun encode(frame: Frame): ByteArray }
class FrameDecoder { fun feed(bytes: ByteArray, length: Int = bytes.size): List<Frame> }

enum class SignalState { NO_LINK, WAITING, LIVE, WARNING, LOST }
class SignalMonitor {
    fun onConnected(nowMs: Long)
    fun onFrame(frame: Frame, nowMs: Long)
    fun onDisconnected(nowMs: Long)
    fun stateAt(nowMs: Long): SignalState
}
object ReconnectPolicy { fun delayMs(attempt: Int): Long } // attempt starts at 0
class JumpFilter { fun accept(fix: Fix, nowMs: Long): Boolean }
```

`WAITING` means connected but no position yet. A disconnect does not hide a position that is still fresh: the
state follows its age until it is lost, then becomes `NO_LINK`.

**Tests in `:core`:**
- [x] Round trip of both frame types, with and without the optional fields. The format carries a version.
- [x] `feed` gives the same frames whether bytes arrive whole, one at a time, or two frames at once.
- [x] A corrupted frame is dropped and the next good one is decoded. Endless garbage does not grow memory.
- [x] NaN, latitude 91, longitude 181 and negative accuracy never become a `Position`.
- [x] Total age of 3000 is `LIVE`, 3001 `WARNING`, 8000 `WARNING`, 8001 `LOST`. A fix sent with
      `ageMs = 2000` turns `WARNING` 1001 ms after it arrives.
- [x] After a disconnect, a position 2000 ms old is still `LIVE`; above 8000 ms the state is `NO_LINK`.
- [x] Heartbeats alone never make an old position `LIVE`.
- [x] After `seq` 500, a new connection starting at `seq` 0 is accepted.
- [x] Speed 0 with no bearing stays `LIVE`.
- [x] `delayMs(0..5)` is 1000, 2000, 4000, 8000, 15000, 15000.
- [x] `JumpFilter`: 60 m/s passes, 80 m/s is dropped, the third of three agreeing fixes passes, and any fix
      passes when the last good one is more than 8000 ms old.

**Build and CI:**
- [x] `scripts/qa-gate.sh` runs unit tests, lint and both release builds, then checks the merged permissions and
      dex contents of both APKs for the two forbidden groups. Prove once that it fails when `INTERNET` is
      added, then remove it.
- [x] CI runs the gate on every pull request, without path filters, and uploads both debug APKs.
- [x] Debug builds are always signed with the committed `keystore/debug.keystore`, so a new CI build installs over
      the last one. Release keys stay out of git.
- [x] Both apps start and show an empty Compose screen with their name. Nothing more.

**Out of scope:** Bluetooth, location, services, real screens.

---

### Phase 1: Bluetooth bridge (extra)

**Problem:** Get one position per second from a phone in a pocket to a tablet in a moving car, and recover from
everything that interrupts it, without anyone touching the phone. HyperOS and EMUI will both try to
stop these apps. This is the hardest phase and carries the largest unknowns, so it ends on the real devices.

**Files:**
- Create: `phone/src/main/java/app/btgpsdeck/phone/`, `deck/src/main/java/app/btgpsdeck/deck/link/`,
  `deck/src/main/java/app/btgpsdeck/deck/location/`
- Modify: both manifests, `docs/DEVICE_CHECKLIST.md`, and in `:core` the frames, their format and `SignalMonitor`

**Interfaces:**
- Consumes: everything in `app.btgpsdeck.core`.
- Changes there: `Frame` gains `val sentAtMs: Long`, the phone's `SystemClock.elapsedRealtime()` when the frame was
  sent. Both frame types carry it, and the format version goes up.
- Produces, in `app.btgpsdeck.deck`:

```kotlin
data class DeckState(
    val signal: SignalState, val phoneGps: GpsState?, val lastFix: Fix?, val phoneName: String?,
)
interface LocationSink { // MockGpsSink is the real one
    fun publish(fix: Fix, receivedAtElapsedNanos: Long): SinkResult
    fun stop()
}
enum class SinkResult { OK, NOT_ALLOWED } // NOT_ALLOWED: not chosen as the mock location app
class DeckLinkService : Service() { companion object { val state: StateFlow<DeckState> } }
```

**Must hold:**
- The deck connects, the phone listens. Only a paired phone chosen once by the user, secure RFCOMM.
- The phone runs no service and requests no location while no tablet is connected.
- The design lists the platform limits already checked. Verify others in the documentation, not from memory.
- `MockGpsSink` stays minimal here: publish while live or warning, stop when lost.
- Extra time in Bluetooth is part of a position's age everywhere: in the signal state and in the published
  `Location`. Compare within one connection only, because the phone's uptime starts again when it restarts.

**Tests in `:core`:**
- [x] A steady delivery time of 200 ms adds nothing to the age.
- [x] After one frame with normal delivery, a position with `ageMs = 0` that was held up 3001 ms longer is
      `WARNING` on arrival, and one held up 8001 ms longer is `LOST`. The next frame on time is `LIVE` again.
- [x] A held-up position does not become `LIVE` when the connection ends right after it.
- [x] After a new connection to a restarted phone, whose uptime begins near 0, a position is `LIVE`.

**Tests, with fake transports and a fake clock:**
- [x] A drop in the middle of a frame, then a reconnect: positions continue, delays follow `ReconnectPolicy`, and
      the attempt counter resets after the first good frame.
- [x] Bluetooth off, then on: the bridge reconnects by itself.
- [x] `DISABLED` and `NO_PERMISSION` from the phone reach `DeckState.phoneGps` within one heartbeat.
- [x] Once the signal is `LOST`, the sink is stopped and gets nothing until a new fix arrives.
- [x] A published `Location` has time, elapsed time and accuracy. Missing speed or bearing stays missing. For a
      position held up 2000 ms in Bluetooth, the elapsed time is 2000 ms earlier.
- [x] A `SecurityException` from the test provider gives `NOT_ALLOWED`, not a crash.
- [x] When the tablet disconnects, the phone stops its GPS request, wake lock and service within 30 s.

**Also deliver:** a debug-only way to replay a recorded drive into the deck, so it can be tried on an emulator
without a phone.

**Device gate, done by Emir. Stop here until it passes:**
- [ ] Both apps swiped away, phone locked in a pocket: open the deck, it goes live.
- [ ] Organic Maps shows and follows the position.
- [ ] 30 minutes of driving with Organic Maps in front: note every drop and how long it lasted.
- [ ] Walk away with the phone, come back: it recovers.

If the phone does not wake, bring the logs and at least two alternatives, with what each costs, before
building one of them.

---

### Phase 2: Organic Maps handover (high)

**Problem:** Turn a working bridge into navigation. A first-time user finds each missing setting explained, "Home"
leads to guidance quickly, and directions are spoken in Turkish through the car's speakers.

**Files:**
- Create: `deck/src/main/java/app/btgpsdeck/deck/setup/`, `deck/src/main/java/app/btgpsdeck/deck/places/`
- Modify: `deck/src/main/java/app/btgpsdeck/deck/location/`, `docs/DEVICE_CHECKLIST.md`

**Interfaces, package `app.btgpsdeck.deck`:**

```kotlin
data class Place(val name: String, val latitude: Double, val longitude: Double)
interface PlaceStore { val places: Flow<List<Place>>; suspend fun save(place: Place); suspend fun remove(name: String) }
interface MapLauncher { fun openMap(): Boolean; fun openPlace(place: Place): Boolean } // false: not installed
enum class SetupItem { BLUETOOTH, PHONE_CHOSEN, LOCATION, MOCK_LOCATION_APP, ORGANIC_MAPS, TURKISH_VOICE, BATTERY_EXEMPTION }
```

**Acceptance:**
- [x] The setup screen shows each `SetupItem` as done or missing, with a button to the right settings page.
      Items the app cannot read, such as EMUI's app launch setting, are shown as instructions.
- [x] Losing the mock location choice during a drive shows up as a clear message within 2 s.
- [x] Organic Maps from F-Droid and from its own APK are both recognized. Check the package names at the source.
- [x] `openPlace` reaches guidance in as few taps as possible. Compare `geo:` with `om://route` in the current
      Organic Maps source, use the better one, and write the taps that remain into the checklist.
- [x] Coordinates are written with a dot under a Turkish locale: `41.0082,28.9784`.
- [x] A name with spaces, `&`, `(` or Turkish letters survives in the link.
- [x] The app detects whether a Turkish voice exists and otherwise explains how to install one. The checklist
      compares at least two free engines on the tablet, starting with eSpeak NG.

**Out of scope:** our own voice, our own route calculation, importing places from other apps.

---

### Phase 3: Deck screen, parking and heat (medium)

**Problem:** Build the screen the driver sees, and let the tablet look after itself when the car stops or heats up.
The design has a sketch. The style is yours: calm, large, readable in sunlight and not blinding at night.

**Files:**
- Create: `core/src/main/kotlin/app/btgpsdeck/core/ParkPolicy.kt`, `core/src/main/kotlin/app/btgpsdeck/core/HeatPolicy.kt`,
  `deck/src/main/java/app/btgpsdeck/deck/ui/`

**Interfaces, package `app.btgpsdeck.core`:**

```kotlin
class ParkPolicy {
    fun onPower(connected: Boolean, nowMs: Long)
    fun onCancel()
    fun remainingMs(nowMs: Long): Long? // null: not counting down; 0: stop now
}
class HeatPolicy { fun onTemperature(tenthsCelsius: Int): Boolean } // true: show the warning
```

**Acceptance:**
- [x] Power gone at 0: `remainingMs(29999)` is 1 and `remainingMs(30000)` is 0. Power back at 5000 gives null.
- [x] After `onCancel`, no new countdown starts until power has returned and gone again.
- [x] Heat: 449 false, 450 true, 430 still true, 429 false.
- [x] At 0 the bridge stops, the wake lock is released and the screen may sleep. When power returns with the deck on
      screen, the bridge starts again by itself.
- [x] While Organic Maps is in front, lost signal, heat and the countdown reach the driver as a notification
      with sound. Signal loss is announced once per loss.
- [x] Speed: 20.0 m/s shows 72, a missing speed shows `--`, a lost signal shows no number.
- [x] The deck can be chosen as the home app and works the same when it is not.
- [x] Screenshots at 1280x800 landscape, day and night, font scale 1.0 and 1.3, nothing cut off or overlapping.
      Add them to the pull request.

**Out of scope:** media controls, widgets, extra gauges.

---

### Phase 4: Review and in-car checklist (medium, small fixes low)

**Problem:** Find what would fail on a real trip, fix what is confirmed, and leave a checklist Emir can finish in the car.

**Files:**
- Modify: `docs/DEVICE_CHECKLIST.md`, `README.md`, and code only for confirmed problems

**Acceptance:**
- [x] A fresh read-only subagent reviews both apps as a strict Android reviewer: leaks over a two-hour trip, anything
      that outlives the drive, reconnect deadlocks, and controls that distract. At most 2 rounds.
- [x] Every line of Review Focus has a passing test. Name the test next to it in this file.
- [x] `docs/DEVICE_CHECKLIST.md` covers, in order: phone setup (HyperOS autostart, battery "no restrictions", location
      "always"), tablet setup (developer options, mock location app, EMUI app launch set to manual), offline map
      download, first pairing, engine start, tunnel, parking, voice over AUX, and 20 minutes in the sun with
      temperature and memory noted (deck at most 80 MB PSS). It says to remove the tablet from a hot parked car.
- [x] Both release APKs build, and the pull request lists their size and permissions.

**Out of scope:** new features and architecture changes. List ideas in the pull request.
