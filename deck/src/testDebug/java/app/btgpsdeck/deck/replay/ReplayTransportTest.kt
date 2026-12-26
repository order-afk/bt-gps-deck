package app.btgpsdeck.deck.replay

import app.btgpsdeck.core.SignalState
import app.btgpsdeck.core.SignalState.LIVE
import app.btgpsdeck.core.SignalState.LOST
import app.btgpsdeck.core.SignalState.NO_LINK
import app.btgpsdeck.core.SignalState.WAITING
import app.btgpsdeck.core.SignalState.WARNING
import app.btgpsdeck.deck.link.Bridge
import app.btgpsdeck.deck.link.FakeSink
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class ReplayTransportTest {
    /** The whole bundled drive through the real bridge. */
    @Test
    fun `bundled drive goes live, stops at a red light, loses the signal in the tunnel and starts over`() = runTest {
        val sink = FakeSink()
        val transport = ReplayTransport(File("src/debug/assets/drive.csv").readLines()) { currentTime }
        val bridge = Bridge("replay", transport, sink, { currentTime * 1_000_000 }, log = {})
        val signals = mutableListOf<SignalState>()
        backgroundScope.launch { bridge.state.collect { if (signals.lastOrNull() != it.signal) signals += it.signal } }
        backgroundScope.launch { bridge.run() }

        advanceTimeBy(200_500)
        assertEquals(listOf(NO_LINK, WAITING, LIVE, WARNING, LOST, LIVE), signals)
        assertEquals("one position per second, none in the tunnel", 200 - 2 - 12, sink.published.size)
        val standing = sink.published.map { it.fix }.filter { it.speedMps == 0f }
        assertTrue("${standing.size} s at the red light", standing.size >= 8 && standing.all { it.bearingDeg == null })

        advanceTimeBy(10_000)
        assertTrue(sink.published.last().receivedAtMs > 205_000)
    }
}
