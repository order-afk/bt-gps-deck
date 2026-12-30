# bt-gps-deck: design

Date: 2026-12-26. Status: approach A approved by Emir in chat. Items marked **[call]** were
decided while writing this down and can still be changed.

## Why

A Huawei MatePad T8 should work as the navigation screen of a 2015 Renault Symbol, without buying
a head unit. The tablet has no usable GPS: Huawei lists GPS as not supported on the KOB2-W09. The
phone in the car, a Poco X7 Pro, has a good one.

So the phone sends its position to the tablet over Bluetooth, and the tablet hands it to
Organic Maps, which already does the map, the search, the offline routes and the voice guidance.

## Goals

- Get in, start the car, and the tablet shows a live position without touching the phone, and with
  at most one tap on the tablet.
- Works with no internet on either device.
- When the position is old, the driver sees that. The map never moves on made-up data.
- When the car is parked, neither device keeps losing battery.

## Not goals

- Our own map, search, routing or live traffic.
- Wi-Fi transport, cloud, accounts, analytics.
- Root, extra hardware, Google services on the tablet.

It has failed, even if it technically works, if the driver has to fiddle with it before each trip
or if it shows a confident but stale position.

## Devices

| | Tablet ("deck") | Phone ("sender") |
|---|---|---|
| Model | MatePad T8 KOB2-W09, 2 GB RAM, 1280x800 landscape | Poco X7 Pro |
| System | Android 10 (API 29), EMUI 10.1, no Google services | HyperOS, recent Android |
| Power | micro-USB 5 V / 1 A from the 12 V socket | own battery or its own charger |
| Sound | 3.5 mm to the car's AUX input | not used |

## Approaches considered

| | Trade-off | Result |
|---|---|---|
| **A. Bridge + Organic Maps** | Small amount of code, fully offline. No live traffic; needs a one-time developer setting on the tablet. | **Picked** |
| B. Our own navigation app | Full control of the look. Also means building search, offline routes and map data. | Later, if ever. The bridge is reused as is. |
| C. Open Headunit (Android Auto) | Live traffic, no code. Wireless works only on some devices, and Android Auto 17.4 broke several ways to connect. | Not picked |

If B becomes interesting: Organic Maps publishes an Android SDK with its renderer, offline search and
routing. It does not promise a stable API.

## How it works

```
Poco X7 Pro                              MatePad T8
:phone app                               :deck app
real GPS, 1 Hz  -- Bluetooth RFCOMM -->  checks, filters, shows state
                                         |
                                         v
                                         Android test provider "gps"
                                         |
                                         v
                                         Organic Maps (map, route, voice)
```

- **The tablet calls, the phone answers. [call]** The deck retries while the car has power. The phone
  runs nothing between trips; the incoming Bluetooth link wakes it.
- **Neither app has the `INTERNET` permission.** (The third app, `:radio`, came on 2026-12-30 and has it. It knows no
  position: see "As built: the own radio" in the [look of the deck](2026-12-30-horizon-design.md).) This is checked on the built APKs. It is why there is
  no Wi-Fi fallback: a TCP socket would need that permission.
- **Paired devices only**, over a secure RFCOMM channel. The position goes nowhere else.
- **No shared clock.** The sender states how old a fix is in milliseconds. The deck adds the time since it
  arrived, measured on its own monotonic clock.
- **Time stuck inside Bluetooth counts too.** Every frame also carries the phone's uptime when it was sent. The two
  uptimes differ by a fixed amount, so the fastest frame of a connection shows what a normal delivery looks like,
  and anything slower than that is added to the age. Without this, a position held up for 20 s would look live
  when it arrives. The first frame of a connection has nothing to be compared with. Approved by Emir on
  2026-12-26, built in Phase 1.

## Rules with exact values

| Rule | Value |
|---|---|
| Send rate | 1 position per second, plus 1 heartbeat per second with the state of the phone's GPS |
| Signal | live up to 3 s old, warning after 3 s, lost after 8 s |
| Age of a position | age when sent + extra time in Bluetooth + time since it arrived |
| When lost | stop feeding the test provider. Never repeat an old position. |
| Reconnect | after 1, 2, 4, 8, then every 15 s, for as long as the car has power |
| Jump filter **[call]** | drop a fix that implies more than 70 m/s, unless three in a row agree with each other or the last good fix is more than 8 s old |
| Parked | external power gone for 30 s, cancellable, then stop the bridge and release the wake lock. Power coming back cancels it. |
| Battery heat | warn at 45.0 °C, clear below 43.0 °C **[call]**. Never turn off the map while driving. |
| Touch targets | at least 56 dp |
| Memory **[call]** | deck at most 80 MB PSS, since Organic Maps runs beside it on 2 GB |

## Deck screen

**The look and the layout are replaced by [Horizon](2026-12-30-horizon-design.md) since 2026-12-30.** The rules below about
the bridge, power, places and the home app still hold.

As built in Phase 3. The left column says how things stand, the right one where to go.

```
+----------------------------------------------------------+
|  ● Canlı               +------------------------------+  |
|                        |                              |  |
|     72                 |         Haritayı aç          |  |
|     km/sa              |                              |  |
|                        +--------------+---------------+  |
|                        |  Ev          |  another one  |  |
|  Poco X7 Pro           +--------------+---------------+  |
|  Tablet 31 °C          | Yer ekle veya sil | Kurulum  |  |
+----------------------------------------------------------+
```

- The look comes from Turkish road signs: green for the map, blue for places, yellow for warnings.
- The place of the speed also holds what to do about a problem, and the parking countdown.
- The age in seconds from the first sketch is left out. A live position is at most 3 s old, so the number would only
  flicker. "Konum gecikiyor" says that it is older.
- Day and night follow the sun where the car is. The app keeps that area in whole degrees.
- The countdown is on the deck at once and makes its sound after 5 s, as the power also drops when the engine starts.
- On battery the bridge also ends 30 s after the screen goes off, and 5 min after the phone is gone, even when the driver
  has cancelled the countdown. The second rule is there because Organic Maps keeps the screen on by itself.
- When the bridge has ended, a message stays, as the map may still be in front. It makes a sound only if the car
  moved after the power went: then the power failed on the road.
- When the power returns with the map in front, the bridge stays off until the deck is opened once. Decided by Emir on
  2026-12-30: Organic Maps has to be opened again anyway, and an automatic start would run the phone's GPS whenever the
  tablet charges at home.
- On the charger the deck keeps the screen on, while it looks for the phone for 2 min at most.
- Turkish UI, all text in string resources. **[call]** Since Phase 8 of the roadmap also English, which is the default.
- The deck can be chosen as the tablet's home app, so it is on screen when the tablet wakes. **[call]**
- A place is saved with "save this position" or by typing coordinates. **[call]**

## What was checked, and what still needs the real devices

Checked on 2026-12-26 in the source of Organic Maps (`f4ef8a9`) and in the Android documentation:

- Organic Maps listens to every enabled system location provider. No code that rejects a mock position
  was found in its Android sources.
- `om://route?sll=…&saddr=…&dll=…&daddr=…&type=vehicle` needs all five values in that order. It
  builds the route from a fixed point, not from "my position", and Organic Maps then turns off following.
  So this link alone probably does not reach running guidance in one tap.
- `ACTION_POWER_CONNECTED` does not reach a closed app. `ACTION_ACL_CONNECTED` does.
- On the phone, a location service started from the background needs `ACCESS_BACKGROUND_LOCATION` and an
  allowed reason to start. A companion device association is one; from API 36 it also reports
  classic Bluetooth connections.
- The `ProviderProperties` form of `addTestProvider` does not exist on API 29. Use the long form.

Checked on 2026-12-30 on emulators (Phase 6 of the [roadmap](../plans/2026-12-30-every-tablet-roadmap.md)): with Google services
Organic Maps asks Google's fused provider, and that passes the positions of the deck on. CI repeats this on every pull request.

Not proven until tried, most dangerous first:

1. HyperOS lets the sender wake up when the tablet connects.
2. EMUI keeps the deck running behind Organic Maps for a whole trip.
3. Organic Maps follows the mock position smoothly on this tablet.
4. EMUI lets another app be the home app.
5. A Turkish voice works. The tablet has no Google voice. Organic Maps lists eSpeak for Turkish, and
   does not list RHVoice, its own recommendation. Decided by Emir on 2026-12-30: eSpeak NG, as SherpaTTS crashes
   on this tablet.

Items 1 to 3 are tried at the end of Phase 1, before anything is built on top.

## Left to the builder

Wire encoding, service structure, how the phone is woken (companion device, Bluetooth broadcast or
both), how the deck starts when power returns, and the visual style of the deck.
