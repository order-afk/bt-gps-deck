package app.btgpsdeck.deck.music

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaDescription
import android.media.browse.MediaBrowser.MediaItem
import android.media.session.MediaSession
import android.os.Bundle
import android.os.Looper
import android.service.media.MediaBrowserService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** A radio app with Android's own service, as far as others see it. */
class RadioApp : MediaBrowserService() {
    var isShut = false
    val pages = mutableMapOf<String, List<MediaItem>>()

    override fun onCreate() {
        super.onCreate()
        sessionToken = MediaSession(this, "radio").sessionToken
    }

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?) = if (isShut) null else BrowserRoot("root", null)

    override fun onLoadChildren(parentId: String, result: Result<List<MediaItem>>) = result.sendResult(pages[parentId])
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PlayerWakerTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val waker = AndroidPlayerWaker(app)
    private val service = Robolectric.buildService(RadioApp::class.java, Intent(MediaBrowserService.SERVICE_INTERFACE)).create().get()

    private fun install() {
        val name = ComponentName(app, RadioApp::class.java)
        shadowOf(app.packageManager).addServiceIfNotPresent(name)
        shadowOf(app.packageManager).addIntentFilterForService(name, IntentFilter(MediaBrowserService.SERVICE_INTERFACE))
        shadowOf(app).setComponentNameAndServiceForBindService(name, service.onBind(Intent(MediaBrowserService.SERVICE_INTERFACE)))
    }

    private fun item(id: String, title: String?, flag: Int) =
        MediaItem(MediaDescription.Builder().setMediaId(id).setTitle(title).build(), flag)

    private fun TestScope.settle() = repeat(5) {
        runCurrent()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `stations come from the list and from the folders in it, once each, and again when they change`() = runTest {
        install()
        val favorite = item("1", " Kral ", MediaItem.FLAG_PLAYABLE)
        service.pages["root"] = listOf(
            favorite, item("all", "Hepsi", MediaItem.FLAG_BROWSABLE), item("gone", "Eski", MediaItem.FLAG_BROWSABLE),
        )
        service.pages["all"] = listOf(
            favorite, item("2", "TRT", MediaItem.FLAG_PLAYABLE), item("3", null, MediaItem.FLAG_PLAYABLE),
            item("deeper", "Türler", MediaItem.FLAG_BROWSABLE),
        )
        val token = async { waker.connect(app.packageName) }
        settle()
        assertEquals(service.sessionToken, token.await())

        var stations = emptyList<Station>()
        val listening = launch { waker.stations().collect { stations = it } }
        settle()
        assertEquals(listOf(Station("1", "Kral"), Station("2", "TRT")), stations)

        service.pages["all"] = emptyList()
        service.notifyChildrenChanged("all")
        settle()
        assertEquals(listOf(Station("1", "Kral")), stations)
        listening.cancel()
        settle()
        waker.release()
    }

    @Test
    fun `app that refuses, or has no such service, gives nothing`() = runTest {
        assertNull(waker.connect(app.packageName))
        assertEquals(Offer(session = false, keys = false), waker.offerOf(app.packageName))
        install()
        assertEquals(Offer(session = true, keys = false), waker.offerOf(app.packageName))
        service.isShut = true
        val token = async { waker.connect(app.packageName) }
        settle()
        assertNull(token.await())
        waker.release()
    }

    @Test
    fun `cancelling connect releases the browser connection`() = runTest {
        install()
        val connecting = launch { waker.connect(app.packageName) }
        runCurrent()
        connecting.cancel()
        settle()
        assertEquals(0, shadowOf(app).boundServiceConnections.size)
    }
}

