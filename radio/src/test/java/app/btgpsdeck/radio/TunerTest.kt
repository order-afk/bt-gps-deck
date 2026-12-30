package app.btgpsdeck.radio

import app.btgpsdeck.core.OwnRadio.Trouble.NO_NETWORK
import app.btgpsdeck.core.OwnRadio.Trouble.STATION
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TunerTest {
    private val stream = FakeStream()
    private val internet = FakeInternet()
    private var last = Reception()

    private fun TestScope.play() = backgroundScope.launch {
        Tuner(stream, internet, { currentTime }, {}).play(station("a")) { last = it }
    }.also { runCurrent() }

    private fun TestScope.fail(failure: Failure) {
        stream.open.single().end.complete(failure)
        runCurrent()
    }

    private fun TestScope.pass(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun `dead station is tried again with growing pauses, and it is to blame`() = runTest {
        play()
        val pauses = List(7) {
            fail(Failure.REFUSED)
            assertEquals(Reception(trouble = STATION), last)
            val from = currentTime
            while (stream.open.isEmpty()) pass(100)
            currentTime - from
        }
        assertEquals(listOf<Long>(1000, 2000, 4000, 8000, 15_000, 15_000, 15_000), pauses)
        stream.open.single().onSound(true)
        assertEquals(Reception(isHeard = true), last)
    }

    @Test
    fun `without a network nothing is tried, and it goes on as soon as there is one`() = runTest {
        play()
        stream.open.single().onSound(true)
        internet.network.value = null
        runCurrent()
        assertTrue("what was loaded is still played", last.isHeard)
        fail(Failure.SILENT)
        assertEquals(Reception(trouble = NO_NETWORK), last)
        pass(20 * 60_000)
        assertEquals(1, stream.connections.size)
        internet.network.value = 2
        runCurrent()
        assertEquals(2, stream.connections.size)
        stream.open.single().onSound(true)
        assertEquals(Reception(isHeard = true), last)
    }

    @Test
    fun `phone in a tunnel is told from a dead station, although the tablet keeps its Wi-Fi`() = runTest {
        play()
        internet.answers = false
        fail(Failure.SILENT)
        assertEquals(NO_NETWORK, last.trouble)
        pass(1000)
        internet.answers = true
        fail(Failure.SILENT)
        assertEquals(STATION, last.trouble)
    }

    @Test
    fun `another network is tried at once, whatever pause is left`() = runTest {
        play()
        repeat(6) {
            fail(Failure.REFUSED)
            pass(15_000)
        }
        fail(Failure.SILENT)
        internet.network.value = 2
        runCurrent()
        assertEquals(1, stream.open.size)
        fail(Failure.REFUSED)
        pass(1000)
        assertEquals("the pauses are short again", 1, stream.open.size)
    }

    @Test
    fun `only a connection that lasted makes the pauses short again`() = runTest {
        play()
        fail(Failure.REFUSED)
        pass(1000)
        stream.open.single().onSound(true)
        pass(3000)
        fail(Failure.REFUSED)
        pass(1500)
        assertTrue(stream.open.isEmpty())
        pass(500)
        stream.open.single().onSound(true)
        pass(10_000)
        fail(Failure.REFUSED)
        pass(1000)
        assertEquals(1, stream.open.size)
    }

    @Test
    fun `an hour without sound ends it, and sound starts the hour anew`() = runTest {
        val playing = play()
        stream.open.single().onSound(true)
        pass(2 * GIVE_UP_MS)
        assertTrue(playing.isActive)
        internet.network.value = null
        fail(Failure.SILENT)
        pass(GIVE_UP_MS - 1000)
        assertTrue(playing.isActive)
        pass(2000)
        assertFalse(playing.isActive)
        assertEquals("nobody listens to the network any more", 0, internet.network.subscriptionCount.value)
    }
}
