package app.btgpsdeck.radio

import android.os.Looper
import androidx.media3.exoplayer.Renderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** The real player against a stream on this computer. It runs on the real clock, as the network does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class ExoStreamTest {
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val stream = ExoStream(RuntimeEnvironment.getApplication(), { _, _, _, _, _ -> arrayOf<Renderer>(SilentRenderer()) })
    private val sounds = mutableListOf<Boolean>()

    @After
    fun tearDown() = scope.cancel()

    private fun play(url: String): Deferred<Failure> = scope.async { stream.play(station("a", url)) { sounds += it } }

    private fun waitFor(what: String, seconds: Long = 15, look: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds)
        while (!look()) {
            assertTrue(what, System.nanoTime() < end)
            shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.MILLISECONDS)
            Thread.sleep(10)
        }
    }

    private fun Deferred<Failure>.failure(): Failure {
        waitFor("it ends") { isCompleted }
        return getCompleted()
    }

    @Test
    fun `stream is heard, and a connection that breaks off is silence`() = LocalServer { _, out -> out.sendMp3() }.use { server ->
        val playing = play(server.url)
        waitFor("it is heard") { sounds.lastOrNull() == true }
        assertTrue("says who it is", server.requests.single().any { it.equals("User-Agent: $USER_AGENT", ignoreCase = true) })
        server.close()
        assertEquals(Failure.SILENT, playing.failure())
    }

    @Test
    fun `each connection starts anew, and none is left behind`() = LocalServer { _, out -> out.sendMp3() }.use { server ->
        repeat(2) {
            sounds.clear()
            val playing = play(server.url)
            waitFor("it is heard") { sounds.lastOrNull() == true }
            playing.cancel()
            waitFor("it has ended") { playing.isCompleted }
        }
        assertEquals("a pause does not go on from a buffer", 2, server.requests.size)
    }

    @Test
    fun `server without such a stream refuses, and a stream that ends may have been cut`() {
        LocalServer { _, out -> out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray()) }.use {
            assertEquals(Failure.REFUSED, play(it.url).failure())
        }
        LocalServer { _, out -> out.sendMp3(frames = 80) }.use { assertEquals(Failure.SILENT, play(it.url).failure()) }
    }

    @Test
    fun `nobody there is silence`() {
        val url = LocalServer { _, _ -> }.use { it.url }
        assertEquals(Failure.SILENT, play(url).failure())
    }
}
