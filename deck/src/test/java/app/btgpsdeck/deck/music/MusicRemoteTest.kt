package app.btgpsdeck.deck.music

import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Looper
import android.view.KeyEvent
import app.btgpsdeck.core.cover.CoverSeed
import app.btgpsdeck.deck.eventLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.emptyFlow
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
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

private const val FOSSIFY = "org.fossify.musicplayer"

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MusicRemoteTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val audio = shadowOf(app.getSystemService(AudioManager::class.java))
    private val sessions = shadowOf(app.getSystemService(MediaSessionManager::class.java))
    private val sent = mutableListOf<Pair<MediaController, Int>>()
    private val moved = mutableListOf<Pair<MediaController, Long>>()
    private val waker = object : PlayerWaker {
        var offer: MediaSession.Token? = null
        val asked = mutableListOf<String>()
        var released = 0
        override fun offerOf(packageName: String) = Offer(session = true, keys = true)
        override fun stations() = emptyFlow<List<Station>>()
        override suspend fun connect(packageName: String) = offer.also { asked += packageName }
        override fun knock(packageName: String, key: KeyEvent) = asked.add("$packageName ${key.keyCode}")
        override fun release() = run { released++; Unit }
    }
    private val remote = MusicRemote(app, waker, { player, to -> moved += player to to }, Dispatchers.Unconfined) { player, key -> if (key.action == KeyEvent.ACTION_DOWN) sent += player to key.keyCode }

    @After
    fun tearDown() = remote.stop()

    private fun grant(granted: Boolean = true) = shadowOf(app.getSystemService(NotificationManager::class.java))
        .setNotificationListenerAccessGranted(MusicAccess.component(app), granted)

    private fun heard(vararg usages: Int) =
        audio.setActivePlaybackConfigurationsFor(usages.map { AudioAttributes.Builder().setUsage(it).build() }, true)
            .also { shadowOf(Looper.getMainLooper()).idle() }

    private fun player(state: Int, metadata: MediaMetadata? = null, packageName: String = "other"): MediaController {
        val controller = MediaController(app, MediaSession(app, "player").sessionToken)
        ReflectionHelpers.setField(controller, "mPackageName", packageName)
        shadowOf(controller).setPlaybackState(playback(state))
        shadowOf(controller).setMetadata(metadata)
        sessions.addController(controller)
        shadowOf(Looper.getMainLooper()).idle()
        return controller
    }

    private fun playback(state: Int, positionMs: Long = 0) = PlaybackState.Builder().setState(state, positionMs, 1f, 1000).build()

    private fun song(title: String?, artist: String? = null, cover: Bitmap? = null) = MediaMetadata.Builder()
        .putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
        .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover).putLong(MediaMetadata.METADATA_KEY_DURATION, 210_000).build()

    private fun keys() = audio.dispatchedMediaKeyEvents.filter { it.action == KeyEvent.ACTION_DOWN }.map { it.keyCode }

    @Test
    fun `without access it knows whether music is heard, and nothing else`() {
        remote.start()
        assertEquals(Music(), remote.music.value)
        heard(AudioAttributes.USAGE_MEDIA)
        assertEquals(Music(playing = true), remote.music.value)
        heard(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        assertEquals("a spoken direction is no music", Music(), remote.music.value)
    }

    @Test
    fun `without access the buttons are the keys of a headset`() = runTest {
        remote.start()
        heard(AudioAttributes.USAGE_MEDIA)
        assertTrue(remote.toggle())
        remote.next()
        remote.previous()
        // Never the one key for both: Media3, which most players are built with, drops it when it comes from another app.
        assertEquals(
            listOf(KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS), keys(),
        )
    }

    @Test
    fun `with access the keys go to the player that is shown`() = runTest {
        grant()
        val paused = player(PlaybackState.STATE_PAUSED, song("Dün"))
        val playing = player(PlaybackState.STATE_PLAYING, song("Bugün"))
        remote.start()
        assertTrue(remote.toggle())
        remote.next()
        shadowOf(playing).executeOnPlaybackStateChanged(playback(PlaybackState.STATE_STOPPED))
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("nobody answers in this test", remote.toggle())
        assertEquals(
            listOf(
                playing to KeyEvent.KEYCODE_MEDIA_PAUSE, playing to KeyEvent.KEYCODE_MEDIA_NEXT,
                paused to KeyEvent.KEYCODE_MEDIA_PLAY,
            ),
            sent,
        )
        assertTrue(keys().isEmpty())
    }

    @Test
    fun `song is moved only in a player that allows it, and only with access`() {
        val playing = player(PlaybackState.STATE_PLAYING, song("Bugün"))
        val movable = PlaybackState.Builder(playback(PlaybackState.STATE_PLAYING)).setActions(PlaybackState.ACTION_SEEK_TO).build()
        remote.start()
        remote.seekTo(60_000)
        remote.stop()

        grant()
        remote.start()
        assertFalse(remote.music.value.canSeek)
        remote.seekTo(60_000)
        assertTrue(moved.isEmpty())

        shadowOf(playing).executeOnPlaybackStateChanged(movable)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(remote.music.value.canSeek)
        remote.seekTo(60_000)
        assertEquals(listOf(playing to 60_000L), moved)
    }

    @Test
    fun `play waits for the player, and a second tap in between does not pause it again`() = runTest {
        remote.start()
        val answered = async { remote.toggle() }
        runCurrent()
        assertTrue(remote.music.value.starting)
        assertTrue(remote.toggle())
        assertEquals("only one key", listOf(KeyEvent.KEYCODE_MEDIA_PLAY), keys())
        heard(AudioAttributes.USAGE_MEDIA)
        assertTrue(answered.await())
        assertEquals(Music(playing = true), remote.music.value)
    }

    @Test
    fun `play that nobody answers says so`() = runTest {
        remote.start()
        assertFalse(remote.toggle())
        assertFalse(remote.music.value.starting)
    }

    @Test
    fun `with access it tells the song of the player that plays`() {
        grant()
        val red = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFD02030.toInt()) }
        player(PlaybackState.STATE_PAUSED, song("Dün"))
        val second = player(PlaybackState.STATE_PLAYING, song(" Bugün ", "Sanatçı", red))
        remote.start()
        with(remote.music.value) {
            assertTrue(playing && hasAccess)
            assertEquals("Bugün", song!!.title)
            assertEquals("Sanatçı", song.artist)
            assertEquals(210_000L, song.durationMs)
            assertEquals(300, song.cover!!.width)
            assertEquals(CoverSeed.ofColor(0xFFD02030.toInt()).hue, song.seed!!.hue, 1.0)
            assertEquals("a second later", 1000L, progress!!.at(2000))
        }

        shadowOf(second).executeOnPlaybackStateChanged(playback(PlaybackState.STATE_STOPPED))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("none plays, so the first one", "Dün", remote.music.value.song!!.title)
        assertFalse(remote.music.value.playing)
        assertEquals("stands still", 0L, remote.music.value.progress!!.at(9000))
    }

    @Test
    fun `player that starts later, and a song without a title`() {
        grant()
        remote.start()
        assertEquals(Music(hasAccess = true), remote.music.value)
        val player = player(PlaybackState.STATE_PLAYING, song(null))
        assertTrue(remote.music.value.playing)
        assertNull(remote.music.value.song)
        shadowOf(player).executeOnMetadataChanged(song("Yeni"))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Yeni", remote.music.value.song!!.title)
    }

    /** Installed, and chosen in an earlier run of the app. */
    private fun choose(packageName: String) {
        val main = ComponentName(packageName, "Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(main)
        shadowOf(app.packageManager).getInternalMutablePackageInfo(packageName).applicationInfo!!.nonLocalizedLabel = "Fossify Müzik"
        PlayerChoice(app).save(packageName)
    }

    @Test
    fun `chosen player is the only one that counts`() = runTest {
        grant()
        choose(FOSSIFY)
        player(PlaybackState.STATE_PLAYING, song("Video"))
        remote.start()
        heard(AudioAttributes.USAGE_MEDIA)
        assertEquals("another app plays", Music(hasAccess = true, player = "Fossify Müzik"), remote.music.value)
        remote.next()
        assertTrue("that app is left alone", sent.isEmpty() && keys().isEmpty())

        val fossify = player(PlaybackState.STATE_PAUSED, song("Şarkı"), FOSSIFY)
        assertEquals("Şarkı", remote.music.value.song!!.title)
        remote.next()
        assertEquals(listOf(fossify to KeyEvent.KEYCODE_MEDIA_NEXT), sent)
        assertTrue("it runs, so nobody has to start it", waker.asked.isEmpty())
        remote.choose(null)
        assertEquals("Video", remote.music.value.song!!.title)
    }

    @Test
    fun `chosen player that does not run is started, and then commanded and shown without access`() = runTest {
        choose(FOSSIFY)
        waker.offer = MediaSession(app, "player").sessionToken
        remote.start()
        assertEquals("Fossify Müzik", remote.music.value.player)
        assertFalse("it only answers with a real player behind it", remote.toggle())
        assertEquals(listOf(FOSSIFY), waker.asked)
        val (controller, key) = sent.single()
        assertEquals(waker.offer to KeyEvent.KEYCODE_MEDIA_PLAY, controller.sessionToken to key)
        shadowOf(controller).executeOnMetadataChanged(song("Kaldığı yer"))
        shadowOf(controller).executeOnPlaybackStateChanged(playback(PlaybackState.STATE_PLAYING))
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(remote.music.value.playing)
        assertEquals("Kaldığı yer", remote.music.value.song!!.title)

        shadowOf(controller).executeOnSessionDestroyed()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("it was closed", Music(player = "Fossify Müzik"), remote.music.value)
    }

    @Test
    fun `chosen player without a session gets the key as from a headset`() = runTest {
        choose(FOSSIFY)
        remote.start()
        assertFalse(remote.toggle())
        val play = "$FOSSIFY ${KeyEvent.KEYCODE_MEDIA_PLAY}"
        assertEquals(listOf(FOSSIFY, play, play), waker.asked)
        assertTrue("and nobody else", keys().isEmpty())
        val before = waker.released
        remote.stop()
        assertTrue(waker.released > before)
    }

    @Test
    fun `chosen player that was removed no longer counts`() {
        choose(FOSSIFY)
        shadowOf(app.packageManager).removePackage(FOSSIFY)
        remote.start()
        assertNull(remote.chosen)
        heard(AudioAttributes.USAGE_MEDIA)
        assertTrue(remote.music.value.playing)
    }

    @Test
    fun `log tells whether a command worked, and never what plays`() = runTest {
        grant()
        player(PlaybackState.STATE_PAUSED, song("Gizli şarkı"), FOSSIFY)
        remote.start()
        remote.toggle()
        val log = app.eventLog().read()
        assertTrue(log, "music: play to $FOSSIFY had no effect, access: true" in log)
        assertFalse("Gizli" in log)
    }

    @Test
    fun `position without a time says nothing about now`() {
        grant()
        val player = player(PlaybackState.STATE_PLAYING, song("Bir"))
        remote.start()
        val untimed = PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 5000, 1f, 0).build()
        shadowOf(player).executeOnPlaybackStateChanged(untimed)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(remote.music.value.playing)
        assertNull(remote.music.value.progress)
    }

    @Test
    fun `stops listening, and looks again when the deck comes back`() {
        grant()
        val player = player(PlaybackState.STATE_PLAYING, song("Bir"))
        remote.start()
        remote.stop()
        assertTrue(shadowOf(player).callbacks.isEmpty())
        grant(false)
        remote.start()
        assertEquals("the access was taken away meanwhile", Music(), remote.music.value)
    }

    @Test
    fun `recycled album art does not crash and still publishes title without cover`() {
        grant()
        val recycled = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply { recycle() }
        player(PlaybackState.STATE_PLAYING, song("Recycled", "Artist", recycled))
        remote.start()
        val shown = remote.music.value.song!!
        assertEquals("Recycled", shown.title)
        assertEquals("Artist", shown.artist)
        assertNull(shown.cover)
        assertNull(shown.seed)
    }

    @Test
    fun `pending cover work is cancelled on track skip and stop and never overwrites the newer song`() = runTest {
        grant()
        val artDispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        val slowRemote = MusicRemote(app, waker, { player, to -> moved += player to to }, artDispatcher) { _, _ -> }
        try {
            val red = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFD02030.toInt()) }
            val blue = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2030D0.toInt()) }
            val controller = player(PlaybackState.STATE_PLAYING, song("First", "A", red))
            slowRemote.start()
            assertEquals("First", slowRemote.music.value.song!!.title)
            assertNull(slowRemote.music.value.song!!.cover)

            // Skip to a second track before First's cover finishes.
            shadowOf(controller).executeOnMetadataChanged(song("Second", "B", blue))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("Second", slowRemote.music.value.song!!.title)
            testScheduler.advanceUntilIdle()
            assertEquals("Second", slowRemote.music.value.song!!.title)
            assertEquals(CoverSeed.ofColor(0xFF2030D0.toInt()).hue, slowRemote.music.value.song!!.seed!!.hue, 1.0)

            // Change to a third track and stop before its cover finishes.
            shadowOf(controller).executeOnMetadataChanged(song("Third", "C", red))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("Third", slowRemote.music.value.song!!.title)
            assertNull(slowRemote.music.value.song!!.cover)
            slowRemote.stop()
            testScheduler.advanceUntilIdle()
            assertNull(slowRemote.music.value.song)
        } finally {
            slowRemote.stop()
        }
    }
}
