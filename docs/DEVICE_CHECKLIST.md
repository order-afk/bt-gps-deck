# Device checklist

Only what cannot be tested without the real tablet and phone. Emir ticks these.

## Phase 0: the apps install and start

Use the `debug-apks` download of the CI run.

- [ ] `phone-debug.apk` installs on the Poco X7 Pro, opens, and shows "BT GPS Telefon" on a dark screen.
- [ ] `deck-debug.apk` installs on the MatePad T8, opens, and shows "BT GPS Tablet" on a dark screen.
- [ ] The APKs of a later CI run install over these without uninstalling.

## Phase 1: the Bluetooth bridge

Install `phone-debug.apk` and `deck-debug.apk` from the same CI run. The two do not understand older builds.

### Set up the phone once

The Android menu names below are from memory and may differ a little on HyperOS.

- [ ] Pair the phone and the tablet in the Bluetooth settings.
- [ ] Open BT GPS Telefon and go through the steps it shows: nearby devices and notifications, precise location,
      location "always", battery, tablet. Bluetooth and location must be on while choosing the tablet. If it is not
      found, open the Bluetooth settings on the tablet and try again.
- [ ] Turn on autostart and set the battery saver to "no restrictions" for the app. The button "Uygulama bilgisini aç"
      leads there. The app cannot read these two settings, so it cannot tell when they are missing.
- [ ] The app says "Hazır".

### Set up the tablet once

- [ ] Open BT GPS Tablet and choose the phone.
- [ ] Turn location on. Without it Android gives nobody a position, not even ours.
- [ ] Unlock the developer options (tap the build number seven times), then "Select mock location app" > BT GPS Tablet.
- [ ] In the battery settings, set the app launch of BT GPS Tablet to manual and allow all three switches.

### The gate: Phase 2 starts only when these pass

Connect the tablet to a charger. On battery the bridge ends 30 seconds after the screen goes off, on purpose. Open
BT GPS Tablet **before** Organic Maps: the map looks for a GPS only once, when it starts.

- [ ] Both apps swiped away, phone locked in a pocket: open BT GPS Tablet, it goes live. Note how long it took.
- [ ] Organic Maps shows and follows the position.
- [ ] 30 minutes of driving with Organic Maps in front: note every drop and how long it lasted.
- [ ] Walk away with the phone until the tablet says "Sinyal kayboldu" or "Telefon aranıyor…", come back: it recovers.

More that only the real devices can show:

- [ ] Turn Bluetooth off and on, once on the tablet and once on the phone: it recovers both times.
- [ ] While it is live, turn Bluetooth off on the tablet: it says at once "Tabletin Bluetooth'u kapalı", and never
      "Telefon aranıyor…". The same when Bluetooth is already off as the app opens.
- [ ] Set the mock location app to "none" while the phone sends positions, then come back to BT GPS Tablet: it does not say
      "Canlı". Choose BT GPS Tablet again: "Canlı" within a few seconds.
- [ ] While it is live, turn location off on the phone: the tablet says so within a few seconds. Turn it on again: live.
- [ ] Take away the phone app's location permission, then open BT GPS Telefon once: the tablet names the missing
      permission. Set it back to "always": live again.
- [ ] Take the tablet off the charger and turn the screen off. After a minute the notifications of both apps are gone.

Unplug the tablet when you are done, also at home. As long as it has power it counts as driving, and the phone's GPS
keeps running.

### Afterwards

Press "Kayıtları paylaş" in both apps and send both texts. They hold times, drops and what woke the phone. They never
hold a position. If the phone did not wake, these decide what to try next, so do not clear the app data first.

## Phase 2: Organic Maps handover

Install both APKs of the new CI run over the old ones. Button and menu names of Organic Maps come from its source
(release 2026.12.23), those of EMUI are from memory.

### Setup screen

Open it with "Eksik ayar: …" or "Kurulum" on the main screen of BT GPS Tablet.

- [ ] The chosen phone and the mock location choice are still there after the update.
- [ ] Switch each setting off once. It then says "Eksik: …", and "✓ …" again after coming back: Bluetooth, location,
      mock location app, battery.
- [ ] Every button opens the page that the text names, above all "Pil kısıtlamasını kaldır" (Android's own question)
      and "Ses ayarlarını aç". Write down any that says "Bu ekran burada açılmıyor".
- [ ] "Ayarları aç", then search for "Uygulama başlatma": BT GPS Tablet can be set to manual there. The app cannot
      read this setting, so it never says whether it is done.
- [ ] Organic Maps shows "✓". Note where it came from: AppGallery, F-Droid or its website.

### From a place to guidance

Before this, download the maps of Türkiye in Organic Maps and plan one route by car. It keeps the last type of route.

- [ ] "Yer ekle veya sil": save "Ev" with "Şu anki konumu yaz" at home, and a place named `Annem (eski ev) & bahçe` with
      typed coordinates.
- [ ] Tap each place on the main screen. Organic Maps opens at the right spot and shows the whole name.
- [ ] Two taps in Organic Maps are left: "Varış yeri", then "Başla". The very first time it also asks "Kabul Et".
      Note it if there are more. Android lets no other app take these two away.
- [ ] While it is already guiding to one place, go back to BT GPS Tablet and tap the other one: the same two taps
      replace the route.

### Losing the mock location choice

- [ ] While it is live, open the developer options and set the mock location app to nothing. Within 2 seconds
      "Harita artık konum almıyor" comes up on top of whatever is on the screen, with a sound.
- [ ] Tap it: BT GPS Tablet opens the setup, which says "Eksik: Sahte konum uygulaması".
- [ ] Choose BT GPS Tablet again: the message goes away and the map follows again.

### Turkish voice

The tablet has no Google voice. Organic Maps speaks with the tablet's **default** engine, so only one at a time can be
tried. For each: install it, make it the default in "Ses ayarlarını aç", close Organic Maps completely and open it
again, set "Sesli Yönlendirme" on and "Ses Dili" to Türkçe, and press "Sesli Yönlendirmeleri Sına". If the first start
of Organic Maps was without a Turkish engine, it has stored English and stays with it until this is changed by hand.

1. **eSpeak NG** (F-Droid, `com.reecedunn.espeak`): small and quick, sounds like a robot.
2. **SherpaTTS** (F-Droid, `org.woheller69.ttsengine`): sounds more natural, needs more memory and computing. Download one
   Turkish voice inside the app over Wi-Fi: `dfki`, `fahrettin` or `fettah`. After that it needs no internet.

The first start of an engine can take longer than the 10 seconds that the setup waits. If it says "Eksik: Türkçe ses" with
an engine installed, open the engine's own app once, then the setup again.

| | eSpeak NG | SherpaTTS, voice: ______ |
|---|---|---|
| Setup screen says "✓ Türkçe ses" | | |
| Organic Maps offers Türkçe and the test is heard | | |
| Heard through the car's speakers over AUX | | |
| Understood at 100 km/h with the window closed | | |
| Street names understood | | |
| "Turn right" comes in time, not after the corner | | |
| Organic Maps still smooth, bridge without drops for 15 minutes | | |

- [ ] Switch Wi-Fi off and test the voice again.
- [ ] Keep the better one and uninstall the other. Write down which one and why.
- [ ] Without any Turkish engine the setup says "Eksik: Türkçe ses" and explains what to install.
