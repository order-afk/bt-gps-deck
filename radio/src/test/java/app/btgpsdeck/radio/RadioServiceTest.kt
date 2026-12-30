package app.btgpsdeck.radio

import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.media.AudioManager
import android.os.Bundle
import android.os.Looper
import android.os.Process
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import app.btgpsdeck.core.OwnRadio
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

private val A = station("a")
private val B = station("b")

@RunWith(RobolectricTestRunner::class)
class RadioServiceTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val audio = shadowOf(app.getSystemService(AudioManager::class.java))
    private val stream = FakeStream()
    private val internet = FakeInternet()
    private lateinit var service: ServiceController<RadioService>
    private lateinit var session: MediaLibrarySession
    private var destroyed = false
    private val player: Player get() = session.player
    private val trouble get() = session.sessionExtras.getString(OwnRadio.TROUBLE)

    private val somebody = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
        app.packageName, 1, Process.myUid(), 1, 1, true, Bundle.EMPTY, true,
    )

    @Before
    fun setUp() {
        app.keepOnly(A, B)
        RadioService.streamOf = { stream }
        RadioService.internetOf = { internet }
        service = Robolectric.buildService(RadioService::class.java).create()
        destroyed = false
        session = service.get().onGetSession(somebody)
        pass(0)
    }

    @After
    fun tearDown() {
        if (!destroyed) service.destroy()
        RadioService.streamOf = { ExoStream(it) }
    }

    private fun pass(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
    private val stopped get() = shadowOf(service.get()).isStoppedBySelf
    private fun focus(change: Int) {
        ReflectionHelpers.callInstanceMethod<AudioManager.OnAudioFocusChangeListener>(
            audio.lastAudioFocusRequest.audioFocusRequest, "getOnAudioFocusChangeListener",
        ).onAudioFocusChange(change)
        pass(0)
    }

    /** As the deck does it: only with the id. */
    private fun tune(station: Station) {
        player.setMediaItem(MediaItem.Builder().setMediaId(station.id).build())
        player.play()
        pass(0)
    }

    private fun hear() {
        stream.open.single().onSound(true)
        pass(0)
    }

    @Test
    fun `station starts by its id, and next and previous go around`() {
        assertFalse(player.playWhenReady)
        assertTrue("nothing is loaded before somebody plays", stream.connections.isEmpty())
        tune(B)
        assertEquals(B to Player.STATE_BUFFERING, stream.open.single().station to player.playbackState)
        hear()
        assertTrue(player.isPlaying)
        assertEquals(B.id to B.name, player.currentMediaItem?.mediaId to player.mediaMetadata.title)
        player.seekToNext()
        pass(0)
        assertEquals(A, stream.open.single().station)
        player.seekToPrevious()
        pass(0)
        assertEquals(B, stream.open.single().station)
        assertEquals(B.id, app.favorites.last)
    }

    @Test
    fun `pause ends the connection at once, and play makes a new one`() {
        tune(A)
        hear()
        player.pause()
        pass(0)
        assertTrue(stream.open.isEmpty())
        assertEquals("paused, and not unknown", Player.STATE_READY, player.playbackState)
        assertFalse(internet.network.subscriptionCount.value > 0)
        player.play()
        pass(0)
        assertEquals(A, stream.open.single().station)
        assertEquals(2, stream.connections.size)
    }

    @Test
    fun `within a minute after a pause the service is gone, also with somebody connected`() {
        tune(A)
        hear()
        pass(3600)
        assertFalse(stopped)
        player.pause()
        pass(40)
        assertFalse(stopped)
        player.play()
        pass(3600)
        assertFalse(stopped)
        player.pause()
        pass(60)
        assertTrue(stopped)
        val next = service.get().onGetSession(somebody)
        assertTrue("the old one was ended, so that the deck lets go", next !== session)
        assertTrue(stream.open.isEmpty())
    }

    @Test
    fun `lost network is told, keeps the service, and ends by itself`() {
        tune(A)
        hear()
        internet.network.value = null
        stream.open.single().end.complete(Failure.SILENT)
        pass(0)
        assertEquals(OwnRadio.Trouble.NO_NETWORK.name, trouble)
        assertTrue("on, and not failed", player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)
        service.get().onTaskRemoved(null)
        pass(600)
        assertFalse(stopped)
        internet.network.value = 2
        pass(0)
        hear()
        assertNull(trouble)
        assertTrue(player.isPlaying)

        stream.open.single().end.complete(Failure.REFUSED)
        pass(0)
        assertEquals(OwnRadio.Trouble.STATION.name, trouble)
        player.pause()
        pass(0)
        assertNull("a paused radio has no trouble", trouble)
    }

    @Test
    fun `mute under directions, live after them, and still on for the deck`() {
        tune(A)
        hear()
        assertTrue("Android must not only make it quieter", audio.lastAudioFocusRequest.audioFocusRequest.willPauseWhenDucked())
        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertTrue(stream.isMuted && player.isPlaying)
        pass(8)
        focus(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(stream.isMuted)
        assertEquals("the stream has gone on meanwhile", 1, stream.connections.size)

        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        pass(31)
        assertTrue("a call costs no data", stream.open.isEmpty() && player.playWhenReady)
        focus(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(stream.isMuted)
        assertEquals(1, stream.open.size)
    }

    @Test
    fun `music that starts pauses the radio, and so does the cable`() {
        tune(A)
        focus(AudioManager.AUDIOFOCUS_LOSS)
        assertFalse(player.playWhenReady)
        assertTrue(stream.open.isEmpty())
        tune(A)
        app.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        pass(0)
        assertFalse(player.playWhenReady)
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        tune(A)
        assertFalse("not during a call", player.playWhenReady)
    }

    @Test
    fun `station that plays stays when it is removed, and an unknown one starts nothing`() {
        tune(B)
        app.favorites.remove(B)
        pass(0)
        assertEquals(B.id, player.currentMediaItem?.mediaId)
        assertEquals(1, stream.connections.size)
        player.pause()
        pass(0)
        assertEquals(A.id, player.currentMediaItem?.mediaId)
        app.favorites.remove(A)
        pass(0)
        assertEquals(Player.STATE_IDLE to C.TIME_UNSET, player.playbackState to player.duration)
        tune(B)
        assertFalse(player.playWhenReady)
    }

    @Test
    fun `only this app and the deck with the same signature get in`() {
        val packages = shadowOf(app.packageManager)
        fun install(name: String, uid: Int, signature: String) {
            packages.installPackage(PackageInfo().apply {
                packageName = name
                @Suppress("DEPRECATION")
                signatures = arrayOf(Signature(signature))
                applicationInfo = ApplicationInfo().also { it.packageName = name; it.uid = uid }
            })
            packages.setPackagesForUid(uid, name)
        }
        assertTrue(app.isOurs(Process.myUid()))
        install(app.packageName, Process.myUid(), "aa")
        install(OwnRadio.DECK_PACKAGE, 20_001, "bb")
        assertFalse("took the name", app.isOurs(20_001))
        install(OwnRadio.DECK_PACKAGE, 20_001, "aa")
        assertTrue(app.isOurs(20_001))
        install("com.other", 20_002, "aa")
        assertFalse(app.isOurs(20_002))
        assertFalse("nobody", app.isOurs(20_003))
    }

    @Test
    fun `reconnecting after the idle stop does not clash with the old session`() {
        service.destroy()
        destroyed = true
        val fresh = Robolectric.buildService(RadioService::class.java).create()
        try {
            val browser = Intent(android.service.media.MediaBrowserService.SERVICE_INTERFACE)
            assertTrue(fresh.get().onBind(browser) != null)
            assertEquals(1, fresh.get().sessions.size)
            pass(45)
            assertTrue(shadowOf(fresh.get()).isStoppedBySelf)
            assertTrue("old session was removed immediately", fresh.get().sessions.isEmpty())
            assertTrue("a new connection gets a fresh session", fresh.get().onBind(browser) != null)
            assertEquals(1, fresh.get().sessions.size)
        } finally {
            fresh.destroy()
        }
    }

    @Test
    fun `station switch that is denied audio focus keeps the current station`() {
        tune(A)
        hear()
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        player.seekToNext()
        pass(0)
        assertEquals(A, stream.open.single().station)
        assertEquals(A.id, player.currentMediaItem?.mediaId)
    }
}

