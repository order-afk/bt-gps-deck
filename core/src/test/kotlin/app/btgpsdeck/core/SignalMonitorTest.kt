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

    /** The phone's uptime is this far behind the deck's. Any value does, as only differences count. */
    private var phoneClockOffsetMs = 70_000L

    private fun position(seq: Long, sentAtMs: Long, ageMs: Long = 0) =
        Frame.Position(seq, sentAtMs - phoneClockOffsetMs, fixAt(ageMs = ageMs))

    private fun heartbeat(seq: Long, sentAtMs: Long) =
        Frame.Heartbeat(seq, sentAtMs - phoneClockOffsetMs, GpsState.FIXED)

    /** A frame that arrives [deliveryMs] after it was sent. */
    private fun SignalMonitor.receivePosition(seq: Long, nowMs: Long, ageMs: Long = 0, deliveryMs: Long = 200) =
        onFrame(position(seq, nowMs - deliveryMs, ageMs), nowMs)

    @Test
    fun `without a connection there is no link`() {
        assertEquals(NO_LINK, monitor.stateAt(0))
    }

    @Test
    fun `connected without a position is waiting`() {
        monitor.onConnected(0)
        monitor.onFrame(heartbeat(0, 0), 100)
        assertEquals(WAITING, monitor.stateAt(60_000))
    }

    @Test
    fun `state follows the age of the position`() {
        monitor.onConnected(0)
        monitor.receivePosition(0, 1000)
        assertEquals(LIVE, monitor.stateAt(1000 + 3000))
        assertEquals(WARNING, monitor.stateAt(1000 + 3001))
        assertEquals(WARNING, monitor.stateAt(1000 + 8000))
        assertEquals(LOST, monitor.stateAt(1000 + 8001))
    }

    @Test
    fun `age before sending counts`() {
        monitor.onConnected(0)
        monitor.receivePosition(0, 1000, ageMs = 2000)
        assertEquals(LIVE, monitor.stateAt(1000 + 1000))
        assertEquals(WARNING, monitor.stateAt(1000 + 1001))
    }

    @Test
    fun `position that was already too old when sent is lost, however old`() {
        monitor.onConnected(0)
        monitor.receivePosition(0, 0, ageMs = 8001)
        assertEquals(LOST, monitor.stateAt(0))
        monitor.receivePosition(1, 10, ageMs = Long.MAX_VALUE)
        assertEquals(LOST, monitor.stateAt(20))
    }

    @Test
    fun `disconnect does not hide a fresh position`() {
        monitor.onConnected(0)
        monitor.receivePosition(0, 0)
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
        monitor.receivePosition(0, 0)
        for (second in 1..9L) monitor.onFrame(heartbeat(second, second * 1000 - 200), second * 1000)
        assertEquals(LOST, monitor.stateAt(9000))
    }

    @Test
    fun `sender that restarts at zero is accepted on a new connection`() {
        monitor.onConnected(0)
        monitor.receivePosition(500, 0)
        monitor.onDisconnected(1000)
        monitor.onConnected(20_000)
        monitor.receivePosition(0, 20_100)
        assertEquals(LIVE, monitor.stateAt(20_100))
    }

    @Test
    fun `repeated frame does not refresh the position`() {
        monitor.onConnected(0)
        monitor.receivePosition(5, 0)
        monitor.receivePosition(5, 4000)
        monitor.receivePosition(4, 4000)
        assertEquals(WARNING, monitor.stateAt(4000))
    }

    @Test
    fun `reconnect keeps a fresh position and then waits for a new one`() {
        monitor.onConnected(0)
        monitor.receivePosition(0, 0)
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
            monitor.onFrame(Frame.Position(second, second * 1000, fix), second * 1000)
            assertEquals(LIVE, monitor.stateAt(second * 1000 + 999))
        }
    }

    @Test
    fun `steady delivery time adds nothing to the age`() {
        monitor.onConnected(0)
        for (second in 1..60L) monitor.receivePosition(second, second * 1000, deliveryMs = 200)
        assertEquals(LIVE, monitor.stateAt(60_000 + 3000))
        assertEquals(WARNING, monitor.stateAt(60_000 + 3001))
    }

    @Test
    fun `time stuck in Bluetooth counts as age`() {
        monitor.onConnected(0)
        monitor.onFrame(heartbeat(0, sentAtMs = 0), 200)

        monitor.receivePosition(1, 10_000, deliveryMs = 200 + 3000)
        assertEquals(LIVE, monitor.stateAt(10_000))
        monitor.receivePosition(2, 20_000, deliveryMs = 200 + 3001)
        assertEquals(WARNING, monitor.stateAt(20_000))
        monitor.receivePosition(3, 30_000, deliveryMs = 200 + 8001)
        assertEquals(LOST, monitor.stateAt(30_000))

        monitor.receivePosition(4, 31_000, deliveryMs = 200)
        assertEquals(LIVE, monitor.stateAt(31_000))
    }

    @Test
    fun `age when sent and time stuck in Bluetooth add up`() {
        monitor.onConnected(0)
        monitor.onFrame(heartbeat(0, sentAtMs = 0), 200)
        monitor.receivePosition(1, 10_000, ageMs = 1500, deliveryMs = 200 + 1501)
        assertEquals(WARNING, monitor.stateAt(10_000))
    }

    @Test
    fun `first position turns out to be old once a faster frame arrives`() {
        monitor.onConnected(0)
        monitor.receivePosition(0, 10_000, deliveryMs = 5000)
        monitor.onFrame(heartbeat(1, sentAtMs = 9900), 10_100)
        assertEquals(WARNING, monitor.stateAt(10_100))
    }

    @Test
    fun `held up position does not become live when the connection ends`() {
        monitor.onConnected(0)
        monitor.onFrame(heartbeat(0, sentAtMs = 0), 200)
        monitor.receivePosition(1, 20_000, deliveryMs = 200 + 5000)
        monitor.onDisconnected(20_001)
        assertEquals(WARNING, monitor.stateAt(20_001))
        monitor.onConnected(21_000)
        assertEquals(WARNING, monitor.stateAt(21_000))
        // The first frame of the new connection says nothing about the old one.
        monitor.onFrame(heartbeat(0, sentAtMs = 21_100), 21_101)
        assertEquals(WARNING, monitor.stateAt(21_101))
        assertEquals(WAITING, monitor.stateAt(20_000 - 5000 + 8001))
    }

    @Test
    fun `phone that restarted is live on its new connection`() {
        monitor.onConnected(0)
        monitor.receivePosition(500, 1000)
        monitor.onDisconnected(2000)
        phoneClockOffsetMs = 59_000 // Its uptime begins near 0 again.
        monitor.onConnected(60_000)
        monitor.receivePosition(0, 60_200)
        assertEquals(LIVE, monitor.stateAt(60_200))
    }

    @Test
    fun `next change is the moment the state changes`() {
        assertEquals(null, monitor.nextChangeAt(0))
        monitor.onConnected(0)
        assertEquals(null, monitor.nextChangeAt(0))
        monitor.receivePosition(0, 1000)
        assertEquals(4001L, monitor.nextChangeAt(1000))
        assertEquals(4001L, monitor.nextChangeAt(4000))
        assertEquals(9001L, monitor.nextChangeAt(4001))
        assertEquals(null, monitor.nextChangeAt(9001))
    }
}
