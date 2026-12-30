# Horizon 3: buttons over the map Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to
> implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Going home and pausing the music take one tap while Organic Maps is in front.

**Architecture:** `DeckLinkService` owns one small overlay window, `MapButtonsWindow`, and is the only one that shows or hides
it. The window holds a `ComposeView`, so it uses the palettes, icons and `MusicRemote` that exist already. `MainActivity` only
tells the service whether the deck can be seen.

**Tech Stack:** As before. No new dependency.

**Spec:** [`2026-12-30-horizon-design.md`](../specs/2026-12-30-horizon-design.md), "Buttons over the map", step 3 of its order
of work.

## Global Constraints

- Everything in `CLAUDE.md` and the constraints of [step 1](2026-12-30-horizon-1-home.md): buttons at least 120 of 800 and
  56 dp, contrast 7:1, no animation, nothing shines at night, Turkish in string resources.
- `SYSTEM_ALERT_WINDOW` is optional. Without it nothing is shown, everything else works, and it never counts as missing.
- The buttons end with the bridge, and are gone while the deck is seen or the screen is off. Nobody listens to players then.
- The driver is never taken away from the map except by the home button.

## Where they stand

The T8 keeps Android's bar at the side, so a map has 1224 x 800 px and not the 1280 of the drawing. In Organic Maps
`e3a3e1f`, at 1.5 px per dp, and the same on two screenshots of the T8 from 2026-12-30:

| | from | to |
|---|---|---|
| its row at the bottom left, with the menu as the last button | 12 | 438 |
| while guiding, its panel (360 dp) | 0 | 540 |
| its position and zoom buttons (48 dp, 8 dp from the edge) | 1140 | 1212 |

The buttons are 288 px wide and stand **70 dp (105 px)** from the edge, at 831 to 1119. The distance is in dp, as those of
Organic Maps are.

*Corrected on 2026-12-30:* this plan first took the row for one in the middle of the screen, and moved the buttons from 116 to
105 px to keep clear of it. On a wide screen the row is at the left (`values-land/layouts.xml`), so 116 would have been free as
well. The place works, so it stays.

## Review Focus

1. The permission is missing or taken away: no crash, and the bridge goes on. → `MapButtonsTest`
2. The screen goes off and on, and the deck comes and goes: never two windows, never one over the deck. → `MapButtonsTest`
3. Play gets no answer: a message, and the map stays in front, as guidance may be running. → `MapButtonsTest`
4. Home while the deck was left on another screen leads to the home screen. → `MainActivityTest`
5. The map gets no position although the link is fine (mock location taken away): the sign is there too. → `MapButtonsTest`

---

### Task 1: The window

**Files:** Create `MapButtonsWindow.kt`, `ui/MapButtons.kt`, `MapButtonsTest.kt`. Modify `DeckLinkService.kt`, `MainActivity.kt`,
the manifest, `strings.xml`, `DeckScreenTest.kt` (pictures), `MainActivityTest.kt`.

**Produces:**
```kotlin
internal class MapButtonsWindow(context: Context, scope: CoroutineScope) { fun show(wanted: Boolean) }
@Composable internal fun MapButtons(light: Light, hasPosition: Boolean, playing: Boolean, home: () -> Unit, toggleMusic: () -> Unit)
DeckLinkService.deckVisible: MutableStateFlow<Boolean>
MainActivity.ACTION_HOME
```

- [x] `MapButtonsTest`: shown while the bridge runs and the deck is not seen; not without the permission; gone with the screen
      and with the bridge.
- [x] It leaves the buttons of Organic Maps free, with the numbers of the table.
- [x] Home starts the deck with `ACTION_HOME`. Play sends the key. Without an answer there is a message and no other screen.
- [x] The sign is there whenever the map gets no position, and goes with the first one.
- [x] `MainActivityTest`: `ACTION_HOME` leads to the home screen from any other. The deck says when it is seen.
- [x] Pictures by day, in low sun and at night, with and without a position, looked at.

### Task 2: The setup

**Files:** Modify `setup/SetupScreen.kt`, `MainActivity.kt`, `strings.xml`, `MainActivityTest.kt`.

- [x] A section "Haritanın üstünde iki düğme (istersen)" with what it is for, and a button to the page of the permission.
- [x] The line `tablet:` of the log also says whether the buttons are allowed, as EMUI may take the permission back.

### Task 3: Documents and check

- [x] "As built in step 3" in the design, `docs/DEVICE_CHECKLIST.md`, `docs/screenshots/horizon-3.png`.
- [x] `./scripts/qa-gate.sh` once.
