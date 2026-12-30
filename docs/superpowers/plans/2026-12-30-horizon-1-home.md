# Horizon 1: look, home screen and "Tümü" Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to
> implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The deck gets the Horizon look, a page with everything on it and a list of apps, and can be used in the car as is.

**Architecture:** The bridge does not change. A pure function turns `DeckState` into an `Outlook` (clear, haze or fog, with
its words), and the sun's height into a palette. The screens for driving are laid out in 800ths of the screen height, by
replacing `LocalDensity`. The setup and the form for places keep dp and the font size, with new colors and the new typeface.

**Tech Stack:** Kotlin, Compose Foundation (no Material), Robolectric with native graphics. No new dependency.

**Spec:** [`2026-12-30-horizon-design.md`](../specs/2026-12-30-horizon-design.md). This is step 1 of its order of work. Music
and the buttons over the map get their own plans when their turn comes.

## Global Constraints

- Everything in `CLAUDE.md`: no `INTERNET`, API 29, a position older than 8 s is never shown, `:core` without Android.
- On the screens for driving: text at least 28 of 800, buttons at least 120 of 800 and at least 56 dp.
- Contrast of text at least 7:1. No animation. App text in Turkish in string resources.
- The debug APK installs over the previous one, and saved places survive it.

## Review Focus

1. Night with a lost signal, or power gone at night: the screen must not turn bright. → `PaletteTest`
2. A long name of a place, or one without a letter in front (`🏠 Ev`, `2. ev`): readable, and no crash. → `DeckScreenTest`, `CoverTest`
3. The countdown for parking while "Tümü" or the list of apps is open: it must show there too. → `MainActivityTest`
4. EMUI keeps its bars on the screen: nothing may be cut off or hidden behind them. → `DeckScreenTest`, a scene that is not as high
5. An app that was removed or cannot be opened from the list: a message, not a crash. → `MainActivityTest`

---

### Task 1: Where the sun is

**Files:** Modify `core/.../Daylight.kt`, `DaylightTest.kt`

**Produces**, replacing `isNight`:
```kotlin
enum class Light { DAY, LOW, NIGHT }
/** [hourDeg] is 0 when the sun is highest, negative before, from -180 to 180. */
data class Sun(val heightDeg: Double, val hourDeg: Double) { val light: Light } // DAY from 8.0 on, NIGHT below -4.0
fun sunAt(latitude: Double, longitude: Double, utcMs: Long): Sun
```

- [x] Tests: the eight times around sunrise and sunset in Istanbul stay, as `heightDeg < -0.833`. Noon in Istanbul on
      2026-06-21 is 72.4° high within 0.5°, with `hourDeg` near 0, negative at 10:00 and positive at 16:00. `Light` changes at 8 and -4.
- [x] Implement, run `./gradlew :core:test`, commit.

### Task 2: A place keeps its color

**Files:** Modify `Place.kt`, `places/SavedPlaces.kt`, `SavedPlacesTest.kt`

**Produces:** `Place(name, latitude, longitude, color: Int = 0)`, `const val PLACE_COLORS = 6`. The store picks the color.

- [x] Tests: seven new places get 0 to 5 and then 0. Places saved without a color get theirs in order, and keep it when the
      first one is removed. A free color is used again. The same name keeps its color.
- [x] Implement, run, commit.

### Task 3: What the sky says

**Files:** Create `ui/Outlook.kt`, `OutlookTest.kt`. Modify `strings.xml`.

**Produces:**
```kotlin
internal enum class Weather { CLEAR, HAZE, FOG }
/** [fix] is null in the fog. [warning]: on a yellow plate. */
internal data class Outlook(val weather: Weather, val title: Int, val hint: Int? = null, val warning: Boolean = false, val fix: Fix? = null)
internal fun outlook(state: DeckState, silent: Boolean): Outlook
@Composable internal fun rememberOutlook(state: DeckState): Outlook // silent after 60 s without the phone
```

- [x] Tests, in this order of importance: bridge ended, Bluetooth off, mock location not allowed, tablet's location off, phone's
      GPS off, phone's permission gone, lost, silent, searching, waiting, late, live. Fog never has a fix. Searching,
      waiting and ended are no warning.
- [x] Implement, run, commit.

### Task 4: Home screen and parking

**Files:** Create `ui/Palette.kt`, `ui/Sky.kt`, `ui/Ground.kt`, seven icons in `res/drawable`, `PaletteTest.kt`, `CoverTest.kt`.
Rewrite `ui/DeckScreen.kt`. Modify `ui/Theme.kt`, `ui/Widgets.kt`, `DeckScreenTest.kt`. Replace Overpass with
`hanken_grotesk_variable.ttf` and its license.

**Produces:**
```kotlin
internal fun palette(light: Light, weather: Weather, parking: Boolean = false): Palette
internal data class Now(val clock: String, val sun: Sun)
@Composable internal fun rememberNow(here: Fix?): Now          // looks again every minute
@Composable internal fun DrivingScreen(ground: Color, content: @Composable () -> Unit) // 1.dp and 1.sp = 1/800 of the height
@Composable internal fun DeckScreen(outlook: Outlook, tablet: TabletState, now: Now, places: List<Place>, missing: Int, actions: DeckActions)
@Composable internal fun ParkingScreen(seconds: Int, light: Light, keepOn: () -> Unit)
internal fun coverLetter(name: String): String?
```

Without the music block the ground is 560, 300, 300 and 120 wide. Values of the colors: the drawings, plus dark fog and dark
parking for the night.

- [x] `PaletteTest`: for every light, weather and parking, each text color has 7:1 on every ground it is written on. At night
      no large area has a luminance above 0.1, whatever the weather.
- [x] `CoverTest`: `Ev` E, `iş` İ, `🏠 Ev` E, `2. ev` 2, `…` null.
- [x] `DeckScreenTest`: the scenes of today in day, low sun and night, at 1280x800 and at 1280x692. Nothing cut off, outside,
      overlapping or scrolled, buttons at least 120 of 800 and 56 dp. Speed as known, unknown or absent.
- [x] Implement, look at `deck/build/screenshots`, commit.

### Task 5: "Tümü", apps, and wiring

**Files:** Create `ui/EverythingScreen.kt`, `apps/InstalledApps.kt`, `apps/AppsScreen.kt`, `InstalledAppsTest.kt`. Modify
`MainActivity.kt`, `setup/SetupScreen.kt`, `AndroidManifest.xml`, `MainActivityTest.kt`.

**Produces:**
```kotlin
internal class InstalledApp(val name: String, val component: ComponentName, val icon: ImageBitmap)
internal suspend fun installedApps(context: Context, blocking: CoroutineDispatcher = Dispatchers.IO): List<InstalledApp>
@Composable internal fun EverythingScreen(outlook: Outlook, light: Light, places: List<Place>, missing: Set<SetupItem>, actions: DeckActions)
@Composable internal fun AppsScreen(apps: List<InstalledApp>?, outlook: Outlook, light: Light, open: (InstalledApp) -> Unit, home: () -> Unit)
```

- [x] `InstalledAppsTest`: only apps with a launcher entry, without the deck itself, in Turkish alphabetical order.
- [x] `MainActivityTest`: Tümü leads to places, apps, setup, tablet settings and back home. An app opens. One that is gone is a
      message. The countdown covers Tümü. The bars are hidden while driving and back in the setup. The setup shows the
      phone's name and the temperature. The log has the density and the low-memory mark.
- [x] `<queries>` gets `MAIN` with `LAUNCHER`. Back leads from the apps to Tümü, and from there home.
- [x] Implement, commit.

### Task 6: Documents and gate

- [x] `DEVICE_CHECKLIST.md`: new names and places of things, the new screens, the log line. The older design points to this one.
- [x] One review of the branch by its author, `./scripts/qa-gate.sh` once, pull request with the debug APKs.
