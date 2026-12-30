package app.btgpsdeck.deck.music

import android.app.Application
import android.app.NotificationManager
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MusicRemoteTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val audio = shadowOf(app.getSystemService(AudioManager::class.java))
    private val sessions = shadowOf(app.getSystemService(MediaSessionManager::class.java))
    private val sent = mutableListOf<Pair<MediaController, Int>>()
    private val remote = MusicRemote(app) { player, key -> if (key.action == KeyEvent.ACTION_DOWN) sent += player to key.keyCode }

    @After
    fun tearDown() = remote.stop()

    private fun grant(granted: Boolean = true) = shadowOf(app.getSystemService(NotificationManager::class.java))
        .setNotificationListenerAccessGranted(MusicAccess.component(app), granted)

    private fun heard(vararg usages: Int) =
        audio.setActivePlaybackConfigurationsFor(usages.map { AudioAttributes.Builder().setUsage(it).build() }, true)
            .also { shadowOf(Looper.getMainLooper()).idle() }

    private fun player(state: Int, metadata: MediaMetadata? = null): MediaController {
        val controller = MediaController(app, MediaSession(app, "player").sessionToken)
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
}
