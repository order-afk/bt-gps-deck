# Horizon 2: music Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to
> implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Music that plays on the tablet is paused, resumed and skipped from the deck, with its title and cover if Emir
allows it.

**Architecture:** `MusicRemote` turns what Android tells about players into one `Music` state, and only listens while the
deck is in front. With notification access it reads the media sessions and commands the one it shows. Without it, it sends
media keys and only knows whether something plays. The colors of the music screen come from the cover, with Prosona's rule in
`:core`.

**Tech Stack:** As before. No new dependency.

**Spec:** [`2026-12-30-horizon-design.md`](../specs/2026-12-30-horizon-design.md), step 2 of its order of work.

## Global Constraints

- Everything in `CLAUDE.md` and the constraints of [step 1](2026-12-30-horizon-1-home.md): text at least 28 and buttons at
  least 120 of 800, contrast 7:1, no animation, Turkish in string resources.
- New permissions are optional: `WRITE_SETTINGS` and the notification listener. Everything else works without them, and they
  never count as a missing setting.
- No notification is ever read. The listener leaves as soon as Android connects it. In Android 10 the access to the media
  sessions depends on the user's grant and not on a connected listener (`MediaSessionService.isEnabledNotificationListener`).

## Review Focus

1. Access is taken away while the deck is open: the buttons go on, and nothing crashes. → `MusicRemoteTest`
2. Play is tapped and no player answers: the list of apps opens, but only if the driver is still there. → `MainActivityTest`
3. A white cover at night must not shine, and text can be read on the color of any cover. → `MusicColorsTest`, pictures
4. Very long titles, or a title of one long word: no broken word, nothing over the bars. → `DeckScreenTest`
5. The signal is lost while the music screen is open: the driver must see it there, as no message comes while the deck is in
   front. → `DeckScreenTest`

---

### Task 1: Colors of a cover

**Files:** Create `core/.../cover/Oklch.kt`, `CoverSeed.kt`, `MusicColors.kt`, `MusicColorsTest.kt`. Ported from Prosona.

**Produces:**
```kotlin
data class CoverSeed(val lightness: Double, val chroma: Double, val hue: Double) // of(argb: IntArray), ofColor(argb: Int), GREY
data class MusicColors(val flood: Int, val onFlood: Int, val soft: Int, val track: Int, val bar: Int, val side: Int, val play: Int, val onPlay: Int)
fun musicColors(seed: CoverSeed, dark: Boolean): MusicColors
```

- [x] `MusicColorsTest`: over many hues, lightnesses and chromas, by day and in the dark: text at least 7:1 on `flood`, `side`
      and `play`. In the dark no luminance above 0.1. A picture that is mostly grey with a red spot gives red.

### Task 2: Remote control

**Files:** Create `music/Music.kt`, `music/MusicRemote.kt`, `music/MusicAccess.kt`, `music/Levels.kt` and their tests. Modify the
manifest.

**Produces:**
```kotlin
internal data class Song(val title: String, val artist: String?, val cover: ImageBitmap?, val seed: CoverSeed?, val durationMs: Long?)
internal data class Progress(val positionMs: Long, val speed: Float, val atMs: Long) { fun at(nowMs: Long): Long }
internal data class Music(val playing: Boolean = false, val starting: Boolean = false, val song: Song? = null, val player: String? = null, val progress: Progress? = null, val hasAccess: Boolean = false)
internal class MusicRemote(context: Context) {
    val music: StateFlow<Music>
    fun start(); fun stop()                 // only listens in between
    suspend fun toggle(): Boolean           // false: nothing answered within 4 s
    fun next(); fun previous()
}
internal class Levels(context: Context) { val volume: Float; val brightness: Float?; fun changeVolume(level: Float); fun changeBrightness(level: Float) }
```

- [x] Without access: playing follows Android's list of active players, and the buttons send media keys.
- [x] With access: title, artist, cover, duration and position of the player that plays, or else of the first one.
- [x] The volume never goes to 0, as the directions use the same one. Using the brightness bar switches automatic brightness off.

### Task 3: Screens

**Files:** Create `ui/MusicScreen.kt`. Modify `ui/DeckScreen.kt`, `ui/EverythingScreen.kt`, `ui/Ground.kt`, `ui/Palette.kt`,
`setup/SetupScreen.kt`, `MainActivity.kt`, strings, icons and the tests of all these.

- [x] Ground 430, 200, 200, 330, 120. The block shows title and artist, and leads to the music screen. Two buttons: play or
      pause, and next.
- [x] Music screen: cover, title, artist, progress, volume, brightness. Below: home, back, play or pause, next.
- [x] "Tümü" gets "Müzik". The setup gets "Müzik (istersen)" with the two permissions.
- [x] `DeckScreenTest` in three lights, `MainActivityTest` for the way there, back and to the apps.

### Task 4: Documents and gate

- [x] `DEVICE_CHECKLIST.md`, "As built in step 2" in the design, `./scripts/qa-gate.sh` once, pull request.
