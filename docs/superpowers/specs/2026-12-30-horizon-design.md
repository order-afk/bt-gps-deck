# Horizon: a new look and a car home screen for the deck

Date: 2026-12-30. **Status: approved by Emir on 2026-12-30**, with all three extras: music, the buttons over the map, and
"Tümü". Items marked **[call]** were decided while writing this down and can still be changed.

Drawings: https://claude.ai/artifact/9gQg6Xn5hm98jBS4LNLPCe (private to Emir). The approved ones are also below.

## Why

Emir asked for a UI and UX that takes inspiration from his apps Prosona and Etona, is original and modern, and makes the
tablet feel like a modern Android Auto in the car. The screen of Phase 3 works, but it only shows a speed and a few
buttons. Leaving the map, changing the music or opening another app still needs Android's own small buttons.

## Goals

- Everything the driver needs in the car is one or two taps away, and the tablet never has to be left for Android's own
  home screen.
- The state of the position is understood without reading.
- It is recognisably from the same hand as Prosona and Etona, and looks like neither.

## Not goals

- Our own map, music player, phone calls, weather or traffic.
- The `INTERNET` permission. It stays out of the deck.
- Any change to the bridge, the phone app, or the rules for age, parking and heat.

It has failed if the driver looks at it longer than before, if a pretty sky makes an old position look fine, or if the
deck slows Organic Maps down.

## Approaches

| | Trade-off | Result |
|---|---|---|
| **Horizon** | Information in the sky, touch on the ground. The sky follows the sun, and fog covers it when the position cannot be trusted. Needs its own drawing code. | **Picked by Emir** |
| Covers | Every place is a cover with its own color and letter. Closest to Prosona. Room for three covers only. | Its covers are used inside Horizon |
| Four corners | Easiest to hit without looking. Room for one place only, and no room for messages. | Not picked |

## The look

![Day, low sun, night, lost signal](horizon/home.png)

- **You look at the sky and touch the ground.** Of 800 px in height the sky takes 512 and the ground 288. On the home
  screen nothing in the sky is a button.
- **From Prosona:** color comes from the content, areas of flat color without rounded corners, covers with one huge letter,
  the typeface Hanken Grotesk. **From Etona:** the painted landscape and very high contrast.
- Hanken Grotesk (SIL OFL) replaces Overpass. It is the same file that Prosona ships.
- **Sizes follow the height of the screen, not dp and font size [call].** The density of the T8 is unknown, and this screen
  is made for one tablet. On the screens for driving, text is at least 28 px of 800 and what matters 36 px. Buttons are at
  least 120 px, about 16 mm, and never under 56 dp. The setup and the form for places keep following the font size.
- Text has a contrast of at least 7:1. A unit test checks every pair.
- Full screen: Android's bars are hidden and come back with a swipe from the edge. The deck shows its own clock.
- Nothing moves. The landscape is vector shapes, drawn again only when something changes.

### Sky

| Sky | When |
|---|---|
| Day | the sun is 8° or more above the horizon **[call]** |
| Low sun, morning and evening | between 8° above and 4° below **[call]** |
| Night | lower than that, with a moon |

The height comes from the formula in `Daylight.kt`. Once a minute the sun moves to where it really is, inside a strip where
it never gets behind the speed or the clock. Without a position the area of the last drive counts, as today.

### Fog

| State | What the driver sees |
|---|---|
| Live | clear view, "Canlı" |
| 3 to 8 s old | the far mountains disappear, yellow plate "Konum gecikiyor", the speed stays |
| Lost, or tablet or phone at fault | fog, no sun, no speed, yellow plate with the reason and what to do |
| Still looking for the phone, waiting for the first position | fog without the plate: nothing is wrong yet |
| Bridge ended | fog, "Bağlantı kapalı", and the map block becomes "Bağlan" |

The colors of the ground go grey with the fog. Yellow then belongs to the warning alone.

### Ground

`Harita` 430, two places 200 each, music 330, `Tümü` 120, of 1280 px. One place takes both slots, and without any place the
slot is "Yer ekle". The first two places in the saved order are shown, the others are in "Tümü".

A place gets one of six colors when it is saved and keeps it **[call]**. Places that exist already get theirs in order.

When a setting is missing, "Tümü" turns yellow and says how many. When the battery is too hot, a yellow plate with the
temperature comes up under the clock. Otherwise the temperature and the name of the phone are in the setup only.

## The other screens

![Power gone, over the map, music, everything](horizon/more.png)

### Parking

The countdown of today, with one button as wide as the screen: "Açık kalsın".

### Buttons over the map

- Two buttons while the bridge runs and the deck is not in front: home, and play or pause. Each 144 x 128 px.
- At the bottom, 116 px from the right edge (105 as built, see step 3). The layouts of Organic Maps (`e3a3e1f`) leave this spot free: while guiding, its
  panel takes 360 dp on the left. Otherwise its bottom row takes 300 dp there. Zoom and position are at the right
  edge.
- They need "display over other apps". Without it nothing is shown, and everything else works. They go away with the bridge.
- When the signal is lost, the home button shows a warning sign, next to the message that exists already.

### Music

**It controls what plays on the tablet, and plays nothing itself.** That works with every MP3 player, and also with
audiobooks.

- The buttons are media keys, which need no permission.
- Title, artist, cover and progress need "notification access". Android offers no smaller permission for this. The app does
  not read notifications, and the setup says so. Without it the block says "Müzik" and the buttons still work.
- The color comes from the cover with Prosona's own rule, ported to `:core` (same author, same license). Without a cover the
  screen draws one with the first letter.
- Two tall bars, as on Prosona's listening screen. Volume needs no permission. Brightness needs "change system settings", and
  without it that bar is not there.
- When nothing plays and nothing can be resumed, the block opens the list of apps.

### Everything ("Tümü")

Home, all places, "Yer ekle", music, apps, setup, tablet settings. More than three places make the page scroll, with half a
row visible at the edge as the sign for it. "Uygulamalar" lists every app that can be opened, so the deck can be the home app
without locking anybody in.

## Constraints that stay

`CLAUDE.md` applies in full. The ones that matter most here: no `INTERNET` in the deck, API 29, 2 GB RAM and at most 80 MB for the deck,
no position older than 8 s, nothing outlives the drive.

New permissions: `SYSTEM_ALERT_WINDOW` and `WRITE_SETTINGS`, and a notification listener. All three are optional and are
asked for in the setup, each with a line on what it is for.

## Not proven until tried

1. ~~Android 10 refuses notification access on tablets that are marked as low on memory.~~ **Settled on 2026-12-30:** the log
   of the T8 says `1224x800, 240 dpi, font 1.0, low memory: false`. So Android does not refuse it, nor the buttons over the
   map. The full screen is 1280x800 and one dp is 1.5 px, so 120 px are 80 dp.
2. EMUI may hide or take back "display over other apps". On 2026-12-30 it survived a restart. The next days are open.
3. Organic Maps stays smooth with the two buttons above it.

If 2 fails, the deck loses the buttons over the map. Nothing else depends on them.

## Order of work

Each step is a pull request of its own and can be used in the car **[call]**.

1. Look, sky, fog, ground, parking, "Tümü" with the list of apps, and the log lines from above.
2. Music.
3. Buttons over the map.

## As built in step 1

What the drawings did not say, or what came out differently. All of it is **[call]**.

- **Fog and parking are dark in low light and at night.** The drawings only had them by day, and a pale grey or amber screen
  would blind the driver in the dark.
- In the evening a place keeps its own color, slightly tinted. In the drawing teal became purple, but the driver finds the
  place by its color.
- Until step 2 there is no music on the ground: `Harita` 560, two places 300 each, `Tümü` 120.
- The reason is the headline on the yellow plate, for example "Telefonda konum kapalı", and what to do is below it. After a
  minute without the phone, "Telefon aranıyor…" becomes "Telefon cevap vermiyor".
- While the plate about the heat is up, there is no sun: both are yellow and would touch.
- In "Tümü" the button is called "Yer ekle veya sil" once there is a place. Below "Ana ekran" the speed or the reason stays
  visible, also in the list of apps.
- The setup and the form for places keep Android's bars, because they need the keyboard and the way back.

## As built in step 2

All of it is **[call]**.

- **No notification is read, and nothing keeps running for the access.** The listener leaves as soon as Android connects it. In
  Android 10 the names of songs depend on the user's grant, not on a connected listener.
- With notification access the buttons go to the player that is shown. Without it Android sends them to the player that was
  heard last.
- **Commands are always separate keys: play, pause, next, previous.** On 2026-12-30 Emir saw the cover of a song in Fossify
  Music Player, while no button worked. Fossify is built with Media3 1.11, like most players. To an app without notification
  access Media3 gives the right to read only. It drops the one key for play and pause and every call of
  `transportControls`, without an error. It also remembers this for 5 minutes after the last command, even if the access is
  granted meanwhile. The separate keys pass, as they are what a headset sends. This was repeated on the JVM with the real
  library, and is not yet tried on the tablet.
- When play gets no answer within 4 s, the list of apps opens with a short message. That is how "nothing can be resumed" is
  found out, as Android does not tell. It does not happen to a driver who has gone to another screen meanwhile.
- **One app can be chosen (Emir, 2026-12-30).** "Kurulum" > "Müzik uygulamasını seç" offers "Otomatik", every app that takes
  music buttons, and on request all apps, so that a radio can be chosen later as well. With a choice:
  - only that app is shown and commanded, and music from others is left alone,
  - when it does not run, play starts it: first by connecting to its media service like a car does, or else by sending the key
    to its receiver like a headset does. A connected player also shows its song without notification access,
  - when it does not play within 8 s, the app itself opens instead of the list of apps.
- The log says for play and pause which app was asked and whether it worked, never what it plays.
- The volume bar never reaches silence, because Organic Maps speaks with the same volume. To have no music, pause it.
- Using the brightness bar switches Android's automatic brightness off, as it would take the change back.
- When something is wrong with the position, "Ana ekran" on the music screen turns into a yellow warning with the reason. No
  message comes while the deck is in front, so the driver would not see it otherwise.
- At night covers are dimmed. The large bars and letters are dimmer than words.
- "Tümü" has one more button, so with three places both rows are full, and from four on it scrolls.

**Moving within a song (asked for by Emir on 2026-12-30).** The bar of the song can be touched and dragged, on 120 of the 800
px in height. The time follows the finger, and the song moves when it is lifted. There is no key for this, so it goes through
`transportControls`, which players built with Media3 take from an app with notification access. The bar has a grip only when
there is access and the player says that it allows it.

## As built in step 3

![By day, in low sun and at night, with and without a position. The white circles stand for buttons of Organic Maps](../../screenshots/horizon-3.png)

- **105 px from the edge, not 116 [call].** 21 px are left to the position button of Organic Maps, and nothing else is near. The
  numbers are in the [plan](../plans/2026-12-30-horizon-3-map-buttons.md).
- **Seen on the T8 on 2026-12-30:** they stand where they were calculated and cover no button of Organic Maps, with the plain
  map and while guiding. After a restart of the tablet they came with the first tap on "Harita".
- They are over every app, not only over the map, as the design says "while the deck is not in front". They are gone while the
  screen is off.
- **Gone while the screen is upright.** Seen on the T8 on 2026-12-30: upright, they cover the arrival time and the distance of
  Organic Maps, and icons of the launcher. The deck is for landscape only. They are back when the tablet is turned back, and the
  bridge goes on meanwhile. Tested on the JVM only.
- **The sign on the home button means: the map gets no position now [call].** So it is also there at the beginning of a drive,
  until the first position comes, and when the fault is the tablet's own. A position that is only late (3 to 8 s) shows no
  sign, as the map still goes by it.
- **Play that gets no answer is only a message [call].** On the deck the list of apps opens then. Over the map that would hide
  the directions a few seconds after the tap.
- The home button always leads to the home screen, also when the deck was left on another one.
- The line `tablet:` of the log now ends with `over other apps: true` or `false`. If EMUI takes the permission back, it is seen
  there.

## As built: the radio

"Radio 1" of the [roadmap](../plans/2026-12-30-every-tablet-roadmap.md), on 2026-12-30. Tested on the JVM only. All of it is
**[call]** unless the roadmap says it.

**What Transistor does.** Read in the source of 4.3.11, as F-Droid publishes it, and in Media3 1.11.0:

- Transistor lets every app browse its stations, and lets unknown apps play, pause, skip and start a station without
  notification access (`onConnectAsync` in `BasePlayerService.kt`). Version 4.1.1 still gave unknown apps an empty list.
- An app that keeps the defaults of Media3 also lets everybody browse. It drops the start of a station from an app without
  notification access, without an error. There is no way to ask beforehand whether it will.
- So the deck tries, and waits up to 8 s. If the station does not play, the screen says so. Without access it names the access
  as the likely reason. With access it says to wait 5 minutes if the access is new, because Media3 remembers the old answer that
  long. Play, pause, next and previous go on working, as they are keys.

**The three levels**

- Stations are covers like the places, with the letter and six colors. They come from the first list of the app and one level of
  folders in it, at most 100. What plays looks like the play button. There are no logos, as they would often need the internet.
- Without stations: play, pause, next and previous, and below the name what the app says that it plays.
- An app that takes no keys has one button that opens it.
- "Uygulamayı aç" is on the first two as well.

**What cannot be known is not shown.** An app without a media session does not tell whether it plays. Then the radio screen has
both "Çal" and "Duraklat", and says that the app does not tell. The card and the button over the map have a sign for both. They
send the opposite of the last command, so after a pause in the app itself the first tap may do nothing.

**One place for both**

- The place goes to the radio when it says that it plays, when a command to it worked, or when an app that says nothing was
  asked to play or was opened from the deck. It goes back when music starts.
- Without notification access Android only says that something is heard. The deck then connects to the radio app, if that lets
  it, and asks whether it plays. If it does not, the connection ends at once. If the app does not answer, sound that begins
  within 8 s after a command to the radio is taken for the radio, and any other for music.
- "Otomatik" for music leaves the radio app out. Without access, and with the radio heard last, "Çal" on the music screen opens
  the list of apps: the key would start the radio.
- With an app that can only be opened, the button over the map opens it, although that hides the map. There is no other way to
  switch it off.
- The deck does not pause the one when it starts the other. The apps do that themselves, as with any two players. Whether the
  tuner of a tablet does so has to be tried.

**Keys to an app without a session** go to its receiver while nothing is heard, and otherwise the way of Android to the app that
is heard. The receiver of Media3 takes nothing but play.

"Tümü" has one more button when a radio app is chosen, so it scrolls from three places on.

## As built: the own radio

"Radio 2" of the [roadmap](../plans/2026-12-30-every-tablet-roadmap.md), on 2026-12-30. Tested on the JVM only. All of it is
**[call]** unless the roadmap says it.

**Who may do what.** The deck and `:radio` check each other's signature. The deck may browse and start stations. So may the
system and apps with notification access, which Android trusts with every player. Everybody else is turned away. The debug key is
in the repository, so with debug builds anybody could sign an app that passes. Only a release key closes that.

**The choice.** With nothing chosen, or with the chosen app removed, the deck takes its own radio. "Radyo yok" in the setup is a choice
too and stays. On a deck from before this phase, "Radyo yok" was not told apart from "never chosen", so there the radio shows up once.

**Live, and nothing in the background**

- Each start opens a new connection, and a pause closes it at once. There is no old buffer to go on from.
- 45 s after a pause the session, the service and the wake lock end. The next tap on a station starts them again.
- The screen of the radio closes itself when it is left, so that none stays in memory.
- When the bridge ends, the deck asks the radio to pause and waits at most 5 s for it. Another radio app gets the same, but only
  if something is heard.

**Directions.** While another app speaks, the radio is silent and its stream goes on, so that it comes back at once and live. After
30 s of that it lets the connection go. This needs the app that speaks to ask Android for the sound. Whether Organic Maps does
has to be tried. A call or another player pauses it, and so does a cable that is pulled.

**When nothing is heard**

- The tablet keeps its Wi-Fi when the phone loses the network, so Android says "connected" in a tunnel. After a failure the radio
  knocks on the hosts of the other stations and of Radio Browser. If none answers, there is no internet, or else the
  station is dead. A station that answers with an error is dead without asking.
- It tries again after 1, 2, 4, 8 and then every 15 s, and at once when Android reports a new network. After 60 minutes without
  sound it gives up and pauses. It counts as playing until then, so the button over the map pauses it.
- The deck reads the reason from the extras of the session, only from its own radio.

**Data.** The screen shows kbit/s and MB per hour for each station. 128 kbit/s are about 58 MB per hour.

**Radio Browser.** The app names itself to the server, takes a random one from the list that DNS gives, goes on to the next if one
fails, and reports a station that the driver starts, not the retries. That report goes out once it is heard.

**Plain http** is allowed in `:radio`, as many stations have nothing else. The deck and the phone app have no internet at all.

## As built for other sizes

Phase 7 of the [roadmap](../plans/2026-12-30-every-tablet-roadmap.md). All of it is **[call]**.

- On 4:3 the sky gets the extra height, and the sun goes down behind the mountains there too. On the music screen the cover, the
  title and the two bars use that height. A square cover is then up to 440 wide instead of 380.
- **Organic Maps on other sizes**, from its source (`31a9159`), in dp. All our sizes get its layouts for landscape. The one for
  low screens (less than 400 dp without Android's bars) only moves its buttons at the left.

| | T8 | 7 inch | 4:3 | 10 inch | small, with Android's bars |
|---|---|---|---|---|---|
| width of the map | 816 | 1024 | 1024 | 1280 | 683 |
| its panels at the left end at (half the screen, or 360 while guiding) | 408 | 512 | 512 | 640 | 360 |
| **our buttons** | 554 to 746 | 738 to 954 | 670 to 946 | 914 to 1202 | about 474 to 613 |
| its zoom and position buttons begin at | 760 | 968 | 960 | 1216 | 627 |

- From a smallest width of 720 dp on, Organic Maps keeps 16 dp from the edge and not 8. The buttons then stand 78 dp from the
  edge instead of 70, so that the gap to the position button stays 14 dp.
- **Not free: the sheets that Organic Maps opens over its whole map**, like its menu and the choice of map layers. They are up to
  640 dp wide, in the middle of the bottom edge, so on every size our buttons can lie over their right end, on the T8 too. No
  place at the bottom avoids that, and the map cannot tell the deck that a sheet is open.

## As built: the icons

![The three icons in two shapes, at 48 and 24, and in the colors of the wallpaper](../../pictures/icons.svg)

Phase 9 of the [roadmap](../plans/2026-12-30-every-tablet-roadmap.md). All of it is **[call]**.

- All three have the mountains and the flat colors of the deck, and one large thing that tells them apart: `:deck` the sun over the
  road by day, `:phone` a pin on the yellow of "Harita", `:radio` the evening sun that sends waves. Color and shape both differ, for those who
  see colors differently and for small sizes.
- They are vectors for adaptive icons, with a layer of one color for the themed icons of Android 13.

## Left to the builder

How the landscape is drawn, how the state maps to a sky, file structure, and the exact shapes and colors within the rules
above.
