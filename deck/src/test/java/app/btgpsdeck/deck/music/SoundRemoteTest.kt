package app.btgpsdeck.deck.music

import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import android.view.KeyEvent.KEYCODE_MEDIA_NEXT
import android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
import android.view.KeyEvent.KEYCODE_MEDIA_PLAY
import app.btgpsdeck.core.OwnRadio
import app.btgpsdeck.core.OwnRadio.Trouble
import app.btgpsdeck.deck.eventLog
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

private const val FM = "com.maker.fmradio"
private const val FOSSIFY = "org.fossify.musicplayer"
private val KRAL = Station("1", "Kral")
private val TRT = Station("2", "TRT")

/** The radio, and the one place that it shares with the music. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SoundRemoteTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val audio = shadowOf(app.getSystemService(AudioManager::class.java))
    private val sessions = shadowOf(app.getSystemService(MediaSessionManager::class.java))
    private val sent = mutableListOf<Int>()
    private val tuned = mutableListOf<String>()
    private lateinit var sound: SoundRemote

    /** An app as it behaves towards others. */
    private inner class Waker(var offer: Offer) : PlayerWaker {
        var token: MediaSession.Token? = null
        val list = MutableStateFlow(emptyList<Station>())
        val knocked = mutableListOf<Int>()
        var connections = 0
        var released = 0
        override fun offerOf(packageName: String) = offer
        override suspend fun connect(packageName: String) = token.also { connections++ }
        override fun stations() = list
        override fun release() = run { released++; Unit }
        override fun knock(packageName: String, key: KeyEvent): Boolean {
            if (offer.keys && key.action == KeyEvent.ACTION_DOWN) knocked += key.keyCode
            return offer.keys
        }
    }

    private val fm = Waker(Offer(session = false, keys = false))
    private val fossify = Waker(Offer(session = true, keys = true))

    private fun TestScope.start(radio: String? = FM, music: String? = null) {
        for (name in listOf(FM, FOSSIFY)) {
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(name, "Main"))
            shadowOf(app.packageManager).getInternalMutablePackageInfo(name).applicationInfo!!.nonLocalizedLabel = name
        }
        PlayerChoice(app).save(music)
        again().apply { chooseRadio(radio); stop() } // Forgets the last command of another test, as the deck and the map share it.
        fm.released = 0
        sound = again()
        sound.start()
        runCurrent()
    }

    private fun TestScope.again(): SoundRemote {
        fun note(key: KeyEvent) { if (key.action == KeyEvent.ACTION_DOWN) sent += key.keyCode }
        return SoundRemote(
            app, backgroundScope, MusicRemote(app, fossify) { _, key -> note(key) },
            RadioRemote(app, fm, { _, id -> tuned += id }) { _, key -> note(key) },
        )
    }

    @After
    fun tearDown() = sound.stop()

    private val radio get() = sound.radio.radio.value!!
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun grant() = shadowOf(app.getSystemService(NotificationManager::class.java))
        .setNotificationListenerAccessGranted(MusicAccess.component(app), true)

    private fun TestScope.heard(isHeard: Boolean) {
        val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
        audio.setActivePlaybackConfigurationsFor(if (isHeard) listOf(media) else emptyList(), true)
        idle()
        runCurrent()
    }

    private fun session(packageName: String): MediaController {
        val controller = MediaController(app, MediaSession(app, "player").sessionToken)
        ReflectionHelpers.setField(controller, "mPackageName", packageName)
        shadowOf(controller).setPlaybackState(playback(PlaybackState.STATE_PAUSED))
        sessions.addController(controller)
        idle()
        return controller
    }

    private fun playback(state: Int) = PlaybackState.Builder().setState(state, 0, 1f, 1000).build()

    private fun TestScope.tells(controller: MediaController, state: Int) {
        shadowOf(controller).executeOnPlaybackStateChanged(playback(state))
        idle()
        runCurrent()
    }

    private fun TestScope.tells(controller: MediaController, station: Station) {
        val metadata = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_MEDIA_ID, station.id)
            .putString(MediaMetadata.METADATA_KEY_TITLE, station.name).build()
        shadowOf(controller).executeOnMetadataChanged(metadata)
        idle()
        runCurrent()
    }

    /** The session of the app that was connected to. Its controller is made by the remote itself. */
    private fun linked(): MediaController {
        val players = ReflectionHelpers.getField<List<Player>>(sound.radio, "players")
        return players.single { it.controller.sessionToken == fm.token }.controller
    }

    /** Lets others in like Transistor does. */
    private fun offersStations() {
        fm.offer = Offer(session = true, keys = true)
        fm.token = MediaSession(app, "radio").sessionToken
        fm.list.value = listOf(KRAL, TRT)
    }

    private fun TestScope.browse() = backgroundScope.launch { sound.radio.browse() }.also { runCurrent() }

    @Test
    fun `without a chosen radio nothing is different`() = runTest {
        start(radio = null)
        assertNull(sound.radio.radio.value)
        heard(true)
        assertEquals(Music(playing = true), sound.music.music.value)
        assertEquals(Source.MUSIC, sound.source.value)
        assertTrue(sound.toggleMusic())
        assertEquals(listOf(KEYCODE_MEDIA_PAUSE), audio.dispatchedMediaKeyEvents.map { it.keyCode }.distinct())
        assertEquals("no radio app is started or asked", 0, fm.connections)
    }

    @Test
    fun `app that lets us in shows its stations and starts one, without access`() = runTest {
        offersStations()
        start()
        assertEquals("before anybody asks it for its stations", Reach.KEYS, radio.reach)
        val browsing = browse()
        assertEquals(Reach.STATIONS to listOf(KRAL, TRT), radio.reach to radio.stations)

        val worked = async { sound.play(TRT) }
        runCurrent()
        assertEquals(listOf(TRT.id), tuned)
        assertTrue(radio.starting && radio.station == TRT.id)
        assertEquals("not before it plays", Source.MUSIC, sound.source.value)
        tells(linked(), TRT)
        tells(linked(), PlaybackState.STATE_PLAYING)
        assertTrue(worked.await())
        assertEquals(true to TRT.id, radio.playing to radio.station)
        assertFalse(radio.starting)
        assertEquals(Source.RADIO, sound.source.value)

        fm.list.value = listOf(TRT)
        runCurrent()
        assertEquals("the app has changed its list", listOf(TRT), radio.stations)
        browsing.cancel()
        assertTrue("no station by name in the log", TRT.name !in app.eventLog().read())
    }

    @Test
    fun `station that is dropped without a word is said on the screen, also while another one plays`() = runTest {
        offersStations()
        start()
        browse()
        assertFalse(sound.play(KRAL))
        assertEquals(KRAL, radio.refused)
        assertFalse(radio.starting || radio.hasAccess)
        assertEquals(Source.MUSIC, sound.source.value)

        tells(linked(), TRT)
        tells(linked(), PlaybackState.STATE_PLAYING)
        assertFalse(sound.play(KRAL))
        assertEquals("the old one goes on", KRAL to TRT.id, radio.refused to radio.station)
        assertTrue("radio: a station to $FM had no effect, access: false" in app.eventLog().read())

        val worked = async { sound.play(KRAL) }
        runCurrent()
        assertNull(radio.refused)
        tells(linked(), KRAL)
        assertTrue(worked.await())
    }

    @Test
    fun `second station that is tapped before the first one answers wins`() = runTest {
        offersStations()
        start()
        browse()
        val first = launch { sound.play(KRAL) }
        runCurrent()
        first.cancel()
        val second = async { sound.play(TRT) }
        runCurrent()
        assertEquals(TRT.id, radio.station)
        tells(linked(), PlaybackState.STATE_PLAYING)
        assertTrue(second.await())
        assertEquals(listOf(KRAL.id, TRT.id), tuned)
    }

    @Test
    fun `app that refuses is left with the keys, or with nothing but to open it`() = runTest {
        fm.offer = Offer(session = true, keys = true)
        start()
        browse()
        assertEquals(1, fm.connections)
        assertEquals(Reach.KEYS, radio.reach)
        assertFalse(radio.asking)
        assertNull("nobody can know", radio.playing)

        fm.offer = Offer(session = true, keys = false)
        sound.chooseRadio(FM)
        browse()
        assertEquals(Reach.OPEN, radio.reach)
        assertFalse(sound.playRadio())
    }

    @Test
    fun `app without stations is asked for a while, and then has the keys`() = runTest {
        offersStations()
        fm.list.value = emptyList()
        start()
        browse()
        assertTrue(radio.asking)
        advanceTimeBy(5000)
        assertFalse(radio.asking)
        assertEquals(Reach.KEYS, radio.reach)
        sound.radio.next()
        assertEquals("to its session, which needs no access", listOf(KEYCODE_MEDIA_NEXT), sent)
    }

    @Test
    fun `tuner that says nothing takes keys, and never seems to play`() = runTest {
        fm.offer = Offer(session = false, keys = true)
        start()
        assertTrue(sound.toggleRadio())
        assertEquals(Source.RADIO, sound.source.value)
        assertNull(radio.playing)
        sound.stop() // The map is opened, and the button over it takes over.
        sound = again().apply { start() }
        assertEquals("still the radio", Source.RADIO, sound.source.value)
        assertTrue(sound.toggleRadio())
        assertTrue(sound.toggleRadio())
        sound.radio.next()
        assertEquals(listOf(KEYCODE_MEDIA_PLAY, KEYCODE_MEDIA_PAUSE, KEYCODE_MEDIA_PLAY, KEYCODE_MEDIA_NEXT), fm.knocked)
        assertNull(radio.playing)
        assertTrue("no other app got a key", audio.dispatchedMediaKeyEvents.isEmpty() && sent.isEmpty())
    }

    @Test
    fun `radio that is heard but has no session is paused by Android`() = runTest {
        fm.offer = Offer(session = false, keys = true)
        start()
        sound.playRadio()
        heard(true)
        assertEquals("it was asked just now", Source.RADIO, sound.source.value)
        assertFalse("and is no music", sound.music.music.value.playing)
        sound.radio.pause()
        assertEquals(listOf(KEYCODE_MEDIA_PAUSE), audio.dispatchedMediaKeyEvents.map { it.keyCode }.distinct())
        assertEquals("Media3 ignores a pause that is sent like this", listOf(KEYCODE_MEDIA_PLAY), fm.knocked)
    }

    @Test
    fun `app that can only be opened keeps the place until music starts`() = runTest {
        start()
        assertEquals(Reach.OPEN, radio.reach)
        sound.openedRadio()
        assertEquals(Source.RADIO, sound.source.value)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10))
        heard(true)
        assertEquals(Source.MUSIC, sound.source.value)
        assertTrue(sound.music.music.value.playing)
    }

    @Test
    fun `with access the place changes from music to radio and back, with one app chosen for music`() = runTest {
        grant()
        val radioApp = session(FM)
        val player = session(FOSSIFY)
        start(music = FOSSIFY)
        tells(player, PlaybackState.STATE_PLAYING)
        assertEquals(Source.MUSIC, sound.source.value)

        tells(radioApp, PlaybackState.STATE_PLAYING)
        tells(player, PlaybackState.STATE_PAUSED)
        assertEquals(Source.RADIO to true, sound.source.value to radio.playing)
        assertTrue(sound.toggleRadio())
        tells(radioApp, PlaybackState.STATE_PAUSED)
        assertEquals("a pause does not give the place away", Source.RADIO, sound.source.value)
        val resumed = async { sound.toggleRadio() }
        runCurrent()
        tells(radioApp, PlaybackState.STATE_PLAYING)
        assertTrue(resumed.await())
        assertEquals(listOf(KEYCODE_MEDIA_PAUSE, KEYCODE_MEDIA_PLAY), sent)

        val music = async { sound.toggleMusic() }
        runCurrent()
        tells(player, PlaybackState.STATE_PLAYING)
        assertTrue(music.await())
        assertEquals(Source.MUSIC, sound.source.value)
    }

    @Test
    fun `automatic music leaves the radio out`() = runTest {
        grant()
        val radioApp = session(FM)
        start()
        tells(radioApp, PlaybackState.STATE_PLAYING)
        heard(true)
        assertEquals(Source.RADIO, sound.source.value)
        assertEquals(Music(hasAccess = true), sound.music.music.value)
        assertFalse("the key would go to the radio", sound.toggleMusic())
        assertTrue(sent.isEmpty() && audio.dispatchedMediaKeyEvents.isEmpty())
    }

    @Test
    fun `without access the radio is asked whether it is what is heard`() = runTest {
        offersStations()
        heard(true)
        start()
        assertEquals("it does not play, so it is music", Source.MUSIC, sound.source.value)
        assertEquals("and the app is let go again", 1 to 1, fm.connections to fm.released)

        sound.stop()
        sound = again().apply { start() }
        val connected = backgroundScope.async { sound.playRadio() }
        runCurrent()
        tells(linked(), PlaybackState.STATE_PLAYING)
        assertTrue(connected.await())
        assertEquals(Source.RADIO to true, sound.source.value to radio.playing)
        assertFalse(sound.music.music.value.playing)
    }

    @Test
    fun `app that was removed ends the radio, also while the deck is open`() = runTest {
        fm.offer = Offer(session = false, keys = true)
        start()
        sound.playRadio()
        shadowOf(app.packageManager).removePackage(FM)
        assertFalse(sound.toggleRadio())
        assertNull(sound.radio.radio.value)
        assertEquals(Source.MUSIC, sound.source.value)
        sound.stop()
        sound = again().apply { start() }
        assertNull(sound.radio.chosen)
        heard(true)
        assertEquals(Music(playing = true), sound.music.music.value)
    }

    private fun sign(name: String, signature: String) {
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(name, "Main"))
        val info: PackageInfo = shadowOf(app.packageManager).getInternalMutablePackageInfo(name)
        @Suppress("DEPRECATION")
        info.signatures = arrayOf(Signature(signature))
        info.applicationInfo!!.nonLocalizedLabel = name
    }

    /** The radio that belongs to the deck, installed next to it. */
    private fun installOwn(signature: String = "aa") {
        sign(app.packageName, "aa")
        sign(OwnRadio.PACKAGE, signature)
    }

    @Test
    fun `own radio is used if nothing else was chosen, and none stays none`() = runTest {
        installOwn()
        val untouched = PlayerChoice(app, PlayerChoice.RADIO)
        assertEquals(OwnRadio.PACKAGE, untouched.load())
        assertNull("it is no choice for the music", PlayerChoice(app).load())
        start(radio = FM)
        assertEquals(FM, sound.radio.chosen)
        sound.chooseRadio(null)
        assertNull(sound.radio.chosen)
        sound.chooseRadio(FM)
        shadowOf(app.packageManager).removePackage(FM)
        assertFalse(sound.toggleRadio())
        assertEquals("instead of the removed one", OwnRadio.PACKAGE, sound.radio.chosen)
        installOwn(signature = "bb")
        assertNull("somebody else took its name", PlayerChoice(app, PlayerChoice.RADIO).load())
    }

    @Test
    fun `own radio says why nothing is heard, and stays on meanwhile`() = runTest {
        installOwn()
        offersStations()
        start(radio = OwnRadio.PACKAGE)
        browse()
        val worked = async { sound.play(TRT) }
        runCurrent()
        val controller = linked()
        ReflectionHelpers.setField(controller, "mPackageName", OwnRadio.PACKAGE)
        fun tellsTrouble(name: String?) {
            val extras = Bundle().apply { putString(OwnRadio.TROUBLE, name) }
            shadowOf(controller).callbacks.toList().forEach { it.onExtrasChanged(extras) }
            idle()
        }
        tells(controller, TRT)
        tells(controller, PlaybackState.STATE_BUFFERING)
        assertTrue("a tap in a tunnel counts", worked.await())
        assertTrue(radio.isOwn)
        assertNull(radio.trouble)
        tellsTrouble("NO_NETWORK")
        assertEquals(Trouble.NO_NETWORK to true, radio.trouble to radio.playing)
        assertEquals(TRT.id, radio.station)
        tellsTrouble("STATION")
        assertEquals(Trouble.STATION, radio.trouble)
        tellsTrouble("from the future")
        assertNull(radio.trouble)
        tellsTrouble("STATION")
        tells(controller, PlaybackState.STATE_PAUSED)
        assertNull("a paused radio has none", radio.trouble)
    }

    private fun TestScope.endOfDrive(): RadioRemote {
        fun note(key: KeyEvent) { if (key.action == KeyEvent.ACTION_DOWN) sent += key.keyCode }
        return RadioRemote(app, fm, { _, id -> tuned += id }) { _, key -> note(key) }
    }

    @Test
    fun `end of the drive pauses the own radio, also while it waits for the network`() = runTest {
        installOwn()
        offersStations()
        start(radio = OwnRadio.PACKAGE)
        sound.stop()
        grant()
        val controller = session(OwnRadio.PACKAGE)
        shadowOf(controller).setPlaybackState(playback(PlaybackState.STATE_BUFFERING))
        val pausing = launch { endOfDrive().pauseForGood() }
        runCurrent()
        assertEquals(listOf(KEYCODE_MEDIA_PAUSE), sent)
        tells(controller, PlaybackState.STATE_PAUSED)
        assertTrue(pausing.isCompleted)
        assertTrue("pause at the end of the drive to ${OwnRadio.PACKAGE} worked" in app.eventLog().read())

        endOfDrive().pauseForGood()
        assertEquals("it is paused already", 1, sent.size)
    }

    @Test
    fun `end of the drive wakes no other radio for nothing`() = runTest {
        offersStations()
        start(radio = FM)
        sound.stop()
        val before = fm.connections
        endOfDrive().pauseForGood()
        assertEquals(before, fm.connections)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `choices of music and radio are independent`() = runTest {
        start(radio = FM, music = FOSSIFY)
        sound.chooseMusic(null)
        assertEquals(FM, sound.radio.chosen)
        sound.chooseMusic(FOSSIFY)
        sound.chooseRadio(null)
        assertEquals(FOSSIFY to null, sound.music.chosen to sound.radio.radio.value)
    }

    @Test
    fun `returning to the deck while own radio waits in a tunnel still shows why, without access`() = runTest {
        installOwn()
        offersStations()
        start(radio = OwnRadio.PACKAGE)
        browse()
        val worked = async { sound.play(TRT) }
        runCurrent()
        val first = linked()
        ReflectionHelpers.setField(first, "mPackageName", OwnRadio.PACKAGE)
        tells(first, TRT)
        tells(first, PlaybackState.STATE_BUFFERING)
        assertTrue(worked.await())

        // Leave the deck for the map and come back while the radio is silent in a tunnel.
        sound.stop()
        fun ownController(state: Int, trouble: Trouble? = null): MediaController {
            val controller = MediaController(app, fm.token!!)
            ReflectionHelpers.setField(controller, "mPackageName", OwnRadio.PACKAGE)
            shadowOf(controller).setPlaybackState(playback(state))
            shadowOf(controller).setMetadata(
                MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_MEDIA_ID, TRT.id)
                    .putString(MediaMetadata.METADATA_KEY_TITLE, TRT.name).build(),
            )
            if (trouble != null) {
                shadowOf(controller).setExtras(Bundle().apply { putString(OwnRadio.TROUBLE, trouble.name) })
            }
            return controller
        }
        fun withController(controller: MediaController): SoundRemote {
            fun note(key: KeyEvent) { if (key.action == KeyEvent.ACTION_DOWN) sent += key.keyCode }
            return SoundRemote(
                app, backgroundScope, MusicRemote(app, fossify) { _, key -> note(key) },
                RadioRemote(app, fm, { _, id -> tuned += id }, controllerOf = { controller }) { _, key -> note(key) },
            )
        }
        heard(false)
        sound = withController(ownController(PlaybackState.STATE_BUFFERING, Trouble.NO_NETWORK))
        sound.start()
        runCurrent()
        assertEquals(Source.RADIO, sound.source.value)
        assertEquals(true, radio.playing)
        assertEquals(TRT.name, radio.title)
        assertEquals(Trouble.NO_NETWORK, radio.trouble)

        // When paused and silent, returning to the deck keeps the radio's place and does not hold the link.
        sound.stop()
        val releasedBefore = fm.released
        sound = withController(ownController(PlaybackState.STATE_PAUSED))
        sound.start()
        runCurrent()
        assertEquals(Source.RADIO, sound.source.value)
        assertTrue(fm.released > releasedBefore)
    }
}

