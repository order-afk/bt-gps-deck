# Device checklist

Only what cannot be tested without the real tablet and phone. Emir ticks these, from top to bottom: first at home, then in
the parked car, then on the road. **On the road a passenger holds the list and looks at the tablet, not the driver.**

Menu names of Android, HyperOS and EMUI are from memory and may differ a little. Those of Organic Maps come from its source
(release 2026.12.23).

When something fails, press "Kayıtları paylaş" in both apps ("Tümü" > "Kurulum" on the tablet) and send both texts, with the time
it happened. They hold times, drops and what woke the phone, never a position. Do not clear the app data first.

## 1. Install (at home)

Use the `debug-apks` download of the latest CI run.

- [ ] `phone-debug.apk` on the Poco X7 Pro and `deck-debug.apk` on the MatePad T8, both over the old ones, without
      uninstalling. The chosen phone, the places and the mock location choice are still there. `radio-debug.apk` comes later, in section 5.

- [ ] Each app has its own icon: a pin on yellow on the phone, a road under the sun and purple arcs on the tablet. They can be told apart at a
      glance, also in "Tümü" > "Uygulamalar", and nothing important is cut off at the edge.

## 2. Phone (at home)

- [ ] Pair the phone and the tablet in the Bluetooth settings.
- [ ] Open BT GPS Telefon and go through its steps: nearby devices and notifications, precise location, location
      **"always"**, battery, tablet. Bluetooth and location must be on while choosing the tablet. If it is not found, open
      the Bluetooth settings on the tablet and try again.
- [ ] "Uygulama bilgisini aç": turn on **autostart** and set the battery saver to **"no restrictions"**. The app cannot read
      these two, so it cannot tell when they are missing.
- [ ] The app says "Hazır".

## 3. Tablet (at home)

- [ ] The text about background kills begins with "Huawei:", and "Ayarları aç" opens the settings. Its words for the switches
      are those of the tablet (write down any that differ). The same on the Poco: it begins with "Xiaomi, Redmi, POCO:".

- [ ] **Developer options:** tap the build number seven times. Then "Select mock location app" > BT GPS Tablet.
- [ ] Turn location on. Without it Android gives nobody a position, not even ours.
- [ ] **App launch:** open the settings, search for "Uygulama başlatma", set BT GPS Tablet to **manual** and allow all three
      switches. The app cannot read this one either.
- [ ] Open BT GPS Tablet > "Tümü" > "Kurulum" and choose the phone. Every line says "✓".
- [ ] Every button there opens the page that its text names. Write down any that says "Bu ekran burada açılmıyor".
- [ ] Switch each setting off once: Bluetooth, location, mock location app, battery. It says "Eksik: …", and "✓ …" again
      after coming back.

## 4. Offline map and voice (at home)

- [ ] Install Organic Maps, **download all maps of Türkiye**, and plan one route by car. It keeps the last type of route.
- [ ] Install **eSpeak NG** (F-Droid, `com.reecedunn.espeak`) and make it the default in "Ses ayarlarını aç". Emir decided
      on it on 2026-12-30. SherpaTTS is out, as it crashes on this tablet.
- [ ] The setup says "✓ Türkçe ses". If it says "Eksik" with the engine installed, open the engine's own app once, as its
      first start can take longer than the 10 seconds that the setup waits.
- [ ] Close Organic Maps completely and open it again. "Sesli Yönlendirme" on, "Ses Dili" Türkçe, then "Sesli Yönlendirmeleri
      Sına" is heard. If its first start was without a Turkish engine, it stays with English until this is changed by hand.
- [ ] Switch Wi-Fi off and test the map and the voice again.

## 5. First connection (at home, tablet on the charger, near a window)

Open BT GPS Tablet **before** Organic Maps: the map looks for a GPS only once, when it starts.

- [ ] Both apps swiped away and the phone locked in a pocket: open BT GPS Tablet, it says "Canlı". Note how long it took.
      This is the most important line of the list. If it fails, send both logs before anything else.
- [x] Organic Maps shows the position. 2026-12-30.
- [x] "Tümü" > "Kurulum" > "Kayıtları paylaş": the line that begins with `tablet:`. 2026-12-30: `1224x800, 240 dpi, font 1.0,
      low memory: false`, so the names of songs and the buttons over the map are possible.
- [ ] The main screen fills the whole tablet, without Android's bars. Nothing is cut off or overlaps. Take a picture of it.
      A swipe from the edge brings the bars back for a moment.
- [ ] The clock is right, and the sun is about as high as outside. After sunset the screen is dark.
- [ ] "Yer ekle" on the main screen, and later "Tümü" > "Yer ekle veya sil": save "Ev" with "Şu anki konumu yaz", and `Annem (eski ev) & bahçe` with typed coordinates. Tap
      each on the main screen: Organic Maps opens at the right spot with the whole name. Places from before the update are
      still there, and each has its own color.
- [ ] "Tümü": every button leads where its name says, and "Uygulamalar" stands on one line. "Uygulamalar" shows all apps and opens them.
- [ ] **Music:** play something in Fossify, then open the deck. The round button pauses and resumes it, the one next to it goes
      to the next song. Tap the song there: the large buttons do the same, and "Geri" too. If one does nothing, send the
      tablet's log. Its lines with `music:` tell which app was asked.
- [ ] "Tümü" > "Kurulum" > "Müzik uygulamasını seç": choose Fossify. Close it completely, press "Çal" on the deck: it goes on with
      the last song within 8 seconds, or else Fossify opens.
- [ ] With Fossify chosen, play a video in another app: the deck stays with Fossify. Back to "Otomatik": it shows the other app.
- [ ] "Tümü" > "Kurulum" > "Bildirim erişimini aç" opens a page where BT GPS Tablet can be switched on. Then the name, the
      artist and the cover of the song are there, and the screen takes the color of the cover. Still so after a restart of
      the tablet.
- [ ] "Parlaklık iznini aç" does the same for the second bar. Both bars follow the finger. At the bottom the directions can
      still be heard, and the screen can still be read.
- [ ] Two taps in Organic Maps are left: "Varış yeri", then "Başla". The first time it also asks "Kabul Et". Note it if there
      are more. While it guides to one place, tapping the other one on the deck replaces the route with the same two taps.

### Things that go wrong on purpose

Wait for "Canlı" before each of them.

- [ ] Bluetooth off and on, once on the tablet and once on the phone: it recovers both times. While it is off on the tablet,
      the deck says "Tabletin Bluetooth'u kapalı", never "Telefon aranıyor…".
- [ ] Location off on the phone while Organic Maps is in front: after about 8 seconds "Sinyal kayboldu" with a sound, only
      once. The deck says why. On again: the message goes away.
- [ ] Take away the phone app's location permission, then open BT GPS Telefon once: the deck names the missing permission.
      Set it back to "always": live again.
- [ ] Location off on the **tablet** while Organic Maps is in front: "Harita artık konum almıyor" with a sound, and the deck
      does not say "Canlı". On again: it follows again.
- [ ] Mock location app set to nothing: within 2 seconds "Harita artık konum almıyor" on top of everything, with a sound. Tap
      it: the setup says "Eksik: Sahte konum uygulaması". Choose BT GPS Tablet again: the map follows again.
- [ ] Walk away with the phone until "Sinyal kayboldu" or "Telefon aranıyor…", come back: it recovers.

### Without power

- [ ] Pull the charger with the deck in front: "Elektrik kesildi" counts down from 30. Plug it in again: back to the speed.
- [ ] The same with Organic Maps in front: after 5 seconds a message with a sound, on top of the map.
- [ ] "Açık kalsın" works on the deck and in the message.
- [ ] Let it run out: "Bağlantı kapalı", the phone's notification is gone within 30 seconds, and the tablet's screen goes to
      sleep. With the map in front, "Harita artık konum almıyor" stays as a message.
- [ ] Plug it in with the deck in front: it connects without a tap.

### Moving within a song

- [ ] On the music screen the bar of the song has a grip. Tap or drag it, in Fossify and in one other app: the song goes on from
      there after the finger is lifted. A live stream has no grip.

### Radio (optional)

- [ ] Does the T8 have an FM radio app of its own? Name: ____________. If there is none, do the steps with Transistor from F-Droid.
- [ ] "Tümü" > "Kurulum" > "Radyo uygulamasını seç" offers it, if need be after "Diğer uygulamaları da göster". The choice of the
      music app stays as it was. "Tümü" now has "Radyo".
- [ ] "Radyo" shows one of three things. Note which one: large station tiles / "Geri, Çal, Duraklat, İleri" / one button that
      opens the app. Send a picture and the log lines with `radio:`.
- [ ] **AUX cable as the antenna:** an FM app needs a plugged cable, or it plays nothing. Does the cable to the car do as an
      antenna, with the engine off and on? Does the FM app still play through the cable, and not from the tablet's speaker?
- [ ] Start the radio, go to the home screen: the card shows the radio. "Harita": the button over the map pauses and resumes it.
      If the sign is play and pause in one, the app does not tell whether it plays, and the first tap may do nothing.
- [ ] Start music while the radio plays: the radio stops, and the card shows the music. The other way round: the music stops. If
      both play at once, note it.
- [ ] **Directions spoken over the radio**, while Organic Maps guides: they can be understood, and the radio gets quieter or
      stops meanwhile and comes back. A tuner in hardware may ignore them.
- [ ] Transistor, with some stations saved in it: its stations are large tiles, and a tap starts one, also without notification
      access. Internet through the phone is enough.
- [ ] Remove the chosen radio app, open the deck: no radio is left, and the music works as before.

### The own radio, BT GPS Radyo (optional)

The tablet needs internet through the phone. Discovery without notification access, stations, local fake-stream playback, audio focus (`PAUSES_ON_DUCKABLE_LOSS`), and deck/overlay controls passed on API 29 and API 35 emulators; real stations, mobile data, EMUI survival, and Organic Maps directions over the radio have not run on a real device yet.

At home:

- [ ] Below the list of stations, "Yolda kapanmasın" begins with "Huawei:", and its button opens the settings.
- [ ] Set the tablet to English for a moment: all three apps speak English, the names of the stations stay, and the setup asks
      for an "English voice". Set it back to Turkish: the chosen phone and the places are still there.
- [ ] Install `radio-debug.apk` from the same `debug-apks`. Change nothing in the setup of the deck. If no other radio app was
      chosen, "Tümü" now has "Radyo" by itself, with five stations as tiles.
- [ ] **Switch notification access off for this step:** a tap on a station starts it. Each of the five plays. Note any that does not.
- [ ] Open BT GPS Radyo. Search "Kral FM", add it, move it to the top, remove another one. The deck shows the same after "Radyo" is
      opened again. Every station shows its kbit/s and MB per hour.
- [ ] Find and add a station whose address begins with `http:`, and one with HLS. Both play.
- [ ] Pause, wait 30 s, play: it is live, not where it stopped. Compare with the same station on the phone.
- [ ] Pause and wait a minute: the notification of the radio is gone. With a computer, `adb shell dumpsys activity services
      app.btgpsdeck.radio` shows no service, and `adb shell dumpsys power` no wake lock of it. A tap on a station still starts it.
- [ ] Memory while it plays: ____ MB, from `adb shell dumpsys meminfo app.btgpsdeck.radio`, the number next to `TOTAL`. Organic Maps
      stays as smooth as without the radio.
- [ ] Screen off or the map in front for 20 minutes: it plays on. If EMUI ends it, open "Uygulama başlatma" in the settings, switch
      BT GPS Radyo to manual and allow all three. Note whether that was needed.
- [ ] "Radyo yok" in the setup: "Radyo" is gone, also after a restart. Then choose BT GPS Radyo again.
- [ ] Switch mobile data off on the phone and leave its hotspot on: within a minute the deck says "İnternet yok". Switch it on: the
      radio goes on by itself. Note the seconds: ____.

On the road:

- [ ] **Data per hour:** note the phone's data counter for the tablet, or for the hotspot, before and after an hour of TRT FM:
      ____ MB. About 58 are expected.
- [ ] **Through a tunnel:** it goes silent, says "İnternet yok" and not that the station is dead, and goes on by itself behind it.
      Note the length of the tunnel and the seconds until it plays: ____.
- [ ] **Directions over the radio**, while Organic Maps guides: the radio is silent while it speaks, every word is understood, and the
      radio comes back at once. If it plays on under the voice, Organic Maps does not ask Android for the sound: send the log.
- [ ] A call on the tablet or music in another app: the radio pauses and stays paused.
- [ ] Switch the engine off: when the bridge ends after 30 s, the radio is paused, also if it was waiting for the network then.

### Buttons over the map (optional)

- [x] "Tümü" > "Kurulum" > "Düğmelere izin ver" opens the page where BT GPS Tablet may be shown over other apps. Allow it, go
      back: the setup says "✓ Harita üstündeki düğmeler".
- [x] "Harita": two buttons at the bottom right. They cover none of the buttons of Organic Maps, neither with the plain map nor
      while it guides. 2026-12-30: right on both pictures.
- [ ] The left one leads to the home screen, also when the deck was left on "Kurulum". On the deck the two buttons are gone.
- [ ] The right one pauses and resumes the music, and the map stays in front. With no player running it says "Müzik başlamadı"
      after some seconds.
- [ ] Location off on the phone: with the message "Sinyal kayboldu" the left button becomes a warning sign. On again: it
      goes back.
- [ ] The map moves and zooms as smoothly as before. If not, compare once with the permission taken away.
- [ ] Unplug and let the countdown run out: the buttons are gone from the map.
- [ ] Hold the tablet upright over the map: the two buttons are gone. Turn it back: they are there again, and the position goes on.
- [ ] Still allowed after a restart of the tablet (yes, 2026-12-30) and on the next day. If not, send the line `tablet:` of the log. Android may
      list its own silent message that the app is shown over others. That is normal.

### Home app (optional)

- [ ] "Kurulum" > "Ana ekranı seç" opens a page where BT GPS Tablet can be chosen. Note its name. If EMUI does not offer it,
      everything else works without it.
- [ ] The home button leads from the map to the deck, and the deck is there when the tablet wakes. All other apps are in
      "Tümü" > "Uygulamalar". The same page brings Huawei's home screen back.

Unplug the tablet when you are done at home. As long as it has power it counts as driving, and the phone's GPS keeps
running.

## 6. Engine start (parked car)

- [ ] Get in with the phone in a pocket and start the engine. The deck says "Canlı" with at most one tap on the tablet.
- [ ] Start the engine with everything running: no message about the power. If there is one, note how long it was gone.
- [ ] The tablet is charging, and the cable does not come loose when it is touched.
- [ ] Nothing on the mount covers the road, the air bag or the controls.

## 7. On the road (with a passenger)

- [ ] Speed: about the same as the car's own, and "0" at a red light, where it stays "Canlı".
- [ ] 30 minutes with Organic Maps in front: note every drop and how long it lasted.
- [ ] **Tunnel:** the message comes once and the map stands still, without jumping. After the tunnel it is live again without
      a tap. Note how long that took.
- [ ] Readable with the sun on it, and not blinding at night, also when the signal is lost. It turns dark by itself after
      sunset.
- [ ] The buttons are hit at the first try while the car moves. Name any that is not.

- [ ] Afterwards look at the tablet's log ("Tümü" > "Kurulum" > "Kayıtları paylaş"): how often does it say "restarted by the
      system"? Each time EMUI has killed the app.

## 8. Voice over AUX (on the road)

- [ ] The directions come through the car's speakers, and so do the two apps' warnings. Note any hum while charging.
- [ ] Directions and street names are understood at 100 km/h with the windows closed.
- [ ] "Turn right" comes in time, not after the corner.
- [ ] With music on, the directions can be understood, and the music comes back after each of them.

## 9. Parking

- [ ] Switch the engine off with Organic Maps in front: the message comes after 5 seconds, and after 30 the bridge ends.
- [ ] Take the phone along: its notification is gone within 30 seconds after that.
- [ ] Come back after 10 minutes and start the engine. Open the deck: it goes live. Note the number of taps.
- [ ] The same after a fuel stop: open BT GPS Tablet once, then "Harita". The map follows again.
- [ ] If the 12 V socket keeps its power with the engine off, note it. Then the tablet has to be unplugged by hand.

## 10. Twenty minutes in the sun

On a drive, with the engine running and Organic Maps guiding.

- [ ] Before and after, note the temperature in "Tümü" > "Kurulum", under "Şu an": ____ °C and ____ °C.
- [ ] After, note the memory of BT GPS Tablet: ____ MB, **at most 80**. With a computer:
      `adb shell dumpsys meminfo app.btgpsdeck.deck`, the number next to `TOTAL`. Without one, "Running services" in the
      developer options gives a rough number.
- [ ] Organic Maps is still smooth, and the bridge had no drops.
- [ ] If "Tablet çok ısındı" shows up at 45 °C, move the tablet out of the sun. Do not heat it on purpose to see this.

**Never leave the tablet in a hot parked car. Take it with you.** Heat can damage the battery and make it swell or burn, and
the app cannot warn once the bridge has ended.

## 11. Another tablet: Android 13 or later, Google services, or another size

Not for the MatePad T8. Only when somebody tries another tablet: emulators have shown these, but no real one.

- [ ] Organic Maps from its own site or from Google Play shows the position, with its switch "Google Play Konum Hizmetleri" left
      on. **With Wi-Fi on too:** Google then also knows a rough position of its own, which no emulator has. If the map jumps or
      stands still, turn that switch off, try again, and send the log.
- [ ] With the phone's location off, the map stands still and does not go on to a position from Wi-Fi.
- [ ] "Tümü" > "Kurulum": below "Bildirim erişimini aç" it explains the lock. Follow it word by word. Write down how the
      tablet's maker names the menu, if it is not "Kısıtlanmış ayarlara izin verme". An early Android 13 has no such menu until it is updated.
- [ ] From Android 15 on the same below "Düğmelere izin ver".
- [ ] On a screen of another size: a picture of the home screen, the music and "Tümü". Nothing is cut off or overlaps.
- [ ] "Harita", with the plain map and while it guides: the two buttons cover none of the buttons of Organic Maps. That they lie
      over the right end of its menu while it is open is known.

## 12. The first signed release

Only after the test in the car (sections 6 to 10) has passed. `scripts/setup-release-key.sh` makes the key, once.

**A release does not install over a debug build**, as it is signed with another key. The debug apps have to be removed first, and that
also removes their permissions and settings.

- [ ] Actions > Release > Run workflow with "draft" ticked. Publish the draft only when the steps below have passed.
- [ ] Write down the places with their coordinates and the stations of the radio. They are gone after the next step.
- [ ] Remove BT GPS Telefon from the phone, and BT GPS Tablet and BT GPS Radyo from the tablet. If the deck was the home app, choose Huawei's
      first.
- [ ] Install all three from the draft. Never mix them with debug builds: the deck would not know its radio.
- [ ] Do sections 2 and 3 again: permissions, autostart, battery, the phone, the mock location app.
- [ ] It says "Canlı", and Organic Maps shows the position.
- [ ] With notification access off, a tap on a station of the own radio starts it. So the two know each other by the new key.
- [ ] Both copies of the key can be read and are not on the same device.
