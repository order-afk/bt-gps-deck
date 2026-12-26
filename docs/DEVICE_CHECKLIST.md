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
