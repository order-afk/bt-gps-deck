package app.btgpsdeck.core

import app.btgpsdeck.core.SignalState.LIVE
import app.btgpsdeck.core.SignalState.LOST
import app.btgpsdeck.core.SignalState.NO_LINK
import app.btgpsdeck.core.SignalState.WAITING
import app.btgpsdeck.core.SignalState.WARNING
import org.junit.Assert.assertEquals
import org.junit.Test

class SignalMonitorTest {
    private val monitor = SignalMonitor()

    private fun position(seq: Long, ageMs: Long = 0) = Frame.Position(seq, fixAt(ageMs = ageMs))

    @Test
    fun `without a connection there is no link`() {
        assertEquals(NO_LINK, monitor.stateAt(0))
    }

    @Test
    fun `connected without a position is waiting`() {
        monitor.onConnected(0)
        monitor.onFrame(Frame.Heartbeat(0, GpsState.SEARCHING), 100)
        assertEquals(WAITING, monitor.stateAt(60_000))
    }

    @Test
    fun `state follows the age of the position`() {
        monitor.onConnected(0)
        monitor.onFrame(position(0), 1000)
        assertEquals(LIVE, monitor.stateAt(1000 + 3000))
        assertEquals(WARNING, monitor.stateAt(1000 + 3001))
        assertEquals(WARNING, monitor.stateAt(1000 + 8000))
        assertEquals(LOST, monitor.stateAt(1000 + 8001))
    }

    @Test
    fun `age before sending counts`() {
        monitor.onConnected(0)
        monitor.onFrame(position(0, ageMs = 2000), 1000)
        assertEquals(LIVE, monitor.stateAt(1000 + 1000))
        assertEquals(WARNING, monitor.stateAt(1000 + 1001))
    }

    @Test
    fun `position that was already too old when sent is lost, however old`() {
        monitor.onConnected(0)
        monitor.onFrame(position(0, ageMs = 8001), 0)
        assertEquals(LOST, monitor.stateAt(0))
        monitor.onFrame(position(1, ageMs = Long.MAX_VALUE), 10)
        assertEquals(LOST, monitor.stateAt(20))
    }

    @Test
    fun `disconnect does not hide a fresh position`() {
        monitor.onConnected(0)
        monitor.onFrame(position(0), 0)
        monitor.onDisconnected(500)
        assertEquals(LIVE, monitor.stateAt(2000))
        assertEquals(WARNING, monitor.stateAt(8000))
        assertEquals(NO_LINK, monitor.stateAt(8001))
    }

    @Test
    fun `disconnect without any position is no link`() {
        monitor.onConnected(0)
        monitor.onDisconnected(500)
        assertEquals(NO_LINK, monitor.stateAt(500))
    }

    @Test
    fun `heartbeats never refresh an old position`() {
        monitor.onConnected(0)
        monitor.onFrame(position(0), 0)
        for (second in 1..9L) monitor.onFrame(Frame.Heartbeat(second, GpsState.FIXED), second * 1000)
        assertEquals(LOST, monitor.stateAt(9000))
    }

    @Test
    fun `sender that restarts at zero is accepted on a new connection`() {
        monitor.onConnected(0)
        monitor.onFrame(position(500), 0)
        monitor.onDisconnected(1000)
        monitor.onConnected(20_000)
        monitor.onFrame(position(0), 20_100)
        assertEquals(LIVE, monitor.stateAt(20_100))
    }

    @Test
    fun `repeated frame does not refresh the position`() {
        monitor.onConnected(0)
        monitor.onFrame(position(5), 0)
        monitor.onFrame(position(5), 4000)
        monitor.onFrame(position(4), 4000)
        assertEquals(WARNING, monitor.stateAt(4000))
    }

    @Test
    fun `reconnect keeps a fresh position and then waits for a new one`() {
        monitor.onConnected(0)
        monitor.onFrame(position(0), 0)
        monitor.onDisconnected(1000)
        monitor.onConnected(2000)
        assertEquals(LIVE, monitor.stateAt(2000))
        assertEquals(WAITING, monitor.stateAt(8001))
    }

    @Test
    fun `standing still without a bearing stays live`() {
        monitor.onConnected(0)
        for (second in 0..60L) {
            val fix = fixAt(speedMps = 0f, bearingDeg = null)
            monitor.onFrame(Frame.Position(second, fix), second * 1000)
            assertEquals(LIVE, monitor.stateAt(second * 1000 + 999))
        }
    }
}
