package app.btgpsdeck.deck.link

import app.btgpsdeck.core.Frame
import app.btgpsdeck.core.FrameEncoder
import app.btgpsdeck.core.GpsState
import app.btgpsdeck.core.SignalState.LIVE
import app.btgpsdeck.core.SignalState.LOST
import app.btgpsdeck.core.SignalState.NO_LINK
import app.btgpsdeck.core.SignalState.WAITING
import app.btgpsdeck.core.SignalState.WARNING
import app.btgpsdeck.deck.SinkResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BridgeTest {
    private val sink = FakeSink()
    private val logged = mutableListOf<String>()

    private class Setup(val phone: FakePhone, val bridge: Bridge) {
        val state get() = bridge.state.value
    }

    private fun TestScope.startBridge(prepare: FakePhone.() -> Unit = {}): Setup {
        val phone = FakePhone(this).apply(prepare)
        val bridge = Bridge("Poco", phone, sink, elapsedNanos = { currentTime * 1_000_000 }, log = logged::add)
        backgroundScope.launch { bridge.run() }
        runCurrent()
        return Setup(phone, bridge)
    }

    /** The phone's normal behaviour for [seconds]. */
    private fun TestScope.drive(phone: FakePhone, seconds: Int) = repeat(seconds) {
        pass(1000)
        phone.sendHeartbeat()
        phone.sendPosition()
        runCurrent()
    }

    private fun TestScope.pass(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun `positions from the phone are live and reach the sink`() = runTest {
        val setup = startBridge()
        assertEquals(WAITING, setup.state.signal)
        assertEquals("Poco", setup.state.phoneName)

        drive(setup.phone, seconds = 3)
        assertEquals(LIVE, setup.state.signal)
        assertEquals(FakePhone.FIX, setup.state.lastFix)
        assertEquals(listOf(1000L, 2000L, 3000L), sink.published.map { it.receivedAtMs })
    }

    @Test
    fun `drop in the middle of a frame costs that frame only`() = runTest {
        val setup = startBridge()
        drive(setup.phone, seconds = 2)
        val cut = FrameEncoder.encode(Frame.Position(99, currentTime, FakePhone.FIX))
        setup.phone.sendBytes(cut.copyOf(cut.size / 2))
        setup.phone.drop()
        runCurrent()
        assertEquals("a fresh position outlives the connection", LIVE, setup.state.signal)
        assertNull(setup.state.phoneGps)

        pass(1000)
        assertEquals(listOf(0L, 3000L), setup.phone.triesAtMs)
        setup.phone.sendHeartbeat()
        setup.phone.sendPosition()
        runCurrent()
        assertEquals(LIVE, setup.state.signal)
        assertEquals(3, sink.published.size)
        assertEquals(1, setup.phone.closed)
    }

    @Test
    fun `retries follow the policy and start again after a good frame`() = runTest {
        val setup = startBridge { reachable = false }
        pass(60_000)
        assertEquals(listOf(0L, 1000, 3000, 7000, 15_000, 30_000, 45_000, 60_000), setup.phone.triesAtMs)

        setup.phone.reachable = true
        pass(15_000)
        setup.phone.triesAtMs.clear()
        // Connected, but it drops before a good frame: not a success yet.
        setup.phone.drop()
        pass(14_999)
        assertEquals(emptyList<Long>(), setup.phone.triesAtMs)
        pass(1)
        assertEquals(1, setup.phone.triesAtMs.size)

        setup.phone.sendHeartbeat()
        setup.phone.drop()
        setup.phone.reachable = false
        setup.phone.triesAtMs.clear()
        val droppedAt = currentTime
        pass(7000)
        assertEquals(listOf(1000L, 3000, 7000), setup.phone.triesAtMs.map { it - droppedAt })
    }

    @Test
    fun `Bluetooth switched on again is tried at once`() = runTest {
        val setup = startBridge()
        drive(setup.phone, seconds = 1)
        // Off: the socket dies, and every try fails until it is on again.
        setup.bridge.onBluetooth(false)
        setup.phone.reachable = false
        setup.phone.drop()
        pass(40_000)
        assertEquals(NO_LINK, setup.state.signal)

        setup.phone.reachable = true
        setup.bridge.onBluetooth(true)
        runCurrent()
        assertEquals(currentTime, setup.phone.triesAtMs.last())
        drive(setup.phone, seconds = 1)
        assertEquals(LIVE, setup.state.signal)
    }

    @Test
    fun `Bluetooth switched off while connected is part of the state at once and until it is on again`() = runTest {
        val setup = startBridge()
        setup.bridge.onBluetooth(true)
        drive(setup.phone, seconds = 2)
        assertFalse(setup.state.bluetoothOff)

        setup.bridge.onBluetooth(false)
        assertTrue("before the socket has noticed anything", setup.state.bluetoothOff)
        setup.phone.reachable = false
        setup.phone.drop()
        repeat(120) {
            pass(1000)
            assertTrue(setup.state.bluetoothOff)
        }

        setup.phone.reachable = true
        setup.bridge.onBluetooth(true)
        assertFalse(setup.state.bluetoothOff)
    }

    @Test
    fun `Bluetooth off stops reconnect attempts until switched on again with reset backoff`() = runTest {
        val setup = startBridge { reachable = false }
        pass(7000)
        assertEquals(listOf(0L, 1000, 3000, 7000), setup.phone.triesAtMs)
        setup.phone.triesAtMs.clear()

        setup.bridge.onBluetooth(false)
        pass(60_000)
        assertTrue("expected 0 attempts while Bluetooth is off", setup.phone.triesAtMs.isEmpty())

        setup.bridge.onBluetooth(true)
        runCurrent()
        val resumedAt = currentTime
        assertEquals(listOf(resumedAt), setup.phone.triesAtMs)
        // Backoff must be reset to 1 s, 3 s, 7 s.
        pass(7000)
        assertEquals(listOf(0L, 1000, 3000, 7000), setup.phone.triesAtMs.map { it - resumedAt })
    }

    @Test
    fun `Bluetooth that was on all along does not shorten the wait for the next try`() = runTest {
        val setup = startBridge { reachable = false }
        setup.bridge.onBluetooth(true)
        pass(7000)
        assertEquals(listOf(0L, 1000, 3000, 7000), setup.phone.triesAtMs)
    }

    @Test
    fun `Bluetooth back on without a notice is found by the next try`() = runTest {
        val setup = startBridge { reachable = false }
        pass(40_000)
        setup.phone.reachable = true
        pass(5000)
        drive(setup.phone, seconds = 1)
        assertEquals(LIVE, setup.state.signal)
    }

    @Test
    fun `state of the phone's GPS arrives with the next heartbeat`() = runTest {
        val setup = startBridge()
        drive(setup.phone, seconds = 1)
        for (gps in listOf(GpsState.DISABLED, GpsState.NO_PERMISSION, GpsState.SEARCHING)) {
            setup.phone.sendHeartbeat(gps)
            runCurrent()
            assertEquals(gps, setup.state.phoneGps)
        }
        setup.phone.drop()
        runCurrent()
        assertNull("an old answer is no answer", setup.state.phoneGps)
    }

    @Test
    fun `lost signal stops the sink until a new fix arrives`() = runTest {
        val setup = startBridge()
        drive(setup.phone, seconds = 1)
        // Tunnel: the link stays up, but there are no positions.
        repeat(8) {
            pass(1000)
            setup.phone.sendHeartbeat(GpsState.SEARCHING)
            runCurrent()
        }
        assertEquals(WARNING, setup.state.signal)
        assertEquals(0, sink.stops)

        pass(1)
        assertEquals(LOST, setup.state.signal)
        assertNull(setup.state.lastFix)
        assertEquals(1, sink.stops)
        assertEquals(1, sink.published.size)
        repeat(5) {
            pass(1000)
            setup.phone.sendHeartbeat(GpsState.SEARCHING)
            runCurrent()
        }
        assertEquals(1, sink.stops)
        assertEquals(1, sink.published.size)

        drive(setup.phone, seconds = 1)
        assertEquals(LIVE, setup.state.signal)
        assertEquals(2, sink.published.size)
    }

    @Test
    fun `heartbeats update phoneGps without resetting WARNING or LOST thresholds`() = runTest {
        val setup = startBridge()
        drive(setup.phone, seconds = 1)
        assertEquals(LIVE, setup.state.signal)

        // Steady heartbeats without positions must update phoneGps while preserving exact 3000 ms / 8000 ms limits.
        pass(1000)
        setup.phone.sendHeartbeat(GpsState.SEARCHING)
        runCurrent()
        assertEquals(GpsState.SEARCHING, setup.state.phoneGps)
        assertEquals(LIVE, setup.state.signal)

        pass(2000)
        assertEquals(LIVE, setup.state.signal)
        pass(1)
        assertEquals(WARNING, setup.state.signal)

        pass(2000)
        setup.phone.sendHeartbeat(GpsState.DISABLED)
        runCurrent()
        assertEquals(GpsState.DISABLED, setup.state.phoneGps)
        assertEquals(WARNING, setup.state.signal)

        pass(2999)
        assertEquals(WARNING, setup.state.signal)
        pass(1)
        assertEquals(LOST, setup.state.signal)
    }

    @Test
    fun `state changes to the millisecond without any frame`() = runTest {
        val setup = startBridge()
        drive(setup.phone, seconds = 1)
        setup.phone.reachable = false
        setup.phone.drop()
        pass(3000)
        assertEquals(LIVE, setup.state.signal)
        pass(1)
        assertEquals(WARNING, setup.state.signal)
        pass(4999)
        assertEquals(WARNING, setup.state.signal)
        pass(1)
        assertEquals(NO_LINK, setup.state.signal)
        assertEquals(1, sink.stops)
    }

    @Test
    fun `time stuck in Bluetooth reaches the sink as age`() = runTest {
        val setup = startBridge()
        drive(setup.phone, seconds = 5)
        pass(2000)
        setup.phone.sendPosition(heldUpMs = 2000)
        runCurrent()
        assertEquals(2000L, sink.published.last().fix.ageMs)
        assertEquals(2000L, setup.state.lastFix?.ageMs)
        assertEquals(LIVE, setup.state.signal)
    }

    @Test
    fun `position that is already lost when it arrives is never published`() = runTest {
        val setup = startBridge()
        setup.phone.sendHeartbeat()
        pass(7000)
        setup.phone.sendHeartbeat()
        pass(4000)
        setup.phone.sendPosition(heldUpMs = 9000)
        runCurrent()
        assertEquals(LOST, setup.state.signal)
        assertEquals(0, sink.published.size)
        assertNull(setup.state.lastFix)
    }

    @Test
    fun `impossible jump is neither shown nor published`() = runTest {
        val setup = startBridge()
        drive(setup.phone, seconds = 1)
        pass(1000)
        setup.phone.sendPosition(FakePhone.FIX.copy(latitude = 40.0))
        runCurrent()
        assertEquals(1, sink.published.size)
        assertEquals(FakePhone.FIX, setup.state.lastFix)
        pass(2001)
        assertEquals("the dropped fix keeps nothing alive", WARNING, setup.state.signal)
    }

    @Test
    fun `phone that goes silent without closing is dropped and tried again`() = runTest {
        val setup = startBridge()
        drive(setup.phone, seconds = 1)
        pass(7999)
        assertEquals(1, setup.phone.triesAtMs.size)
        assertEquals(0, setup.phone.closed)
        pass(1)
        assertEquals(1, setup.phone.closed)
        pass(1000)
        assertEquals(2, setup.phone.triesAtMs.size)
    }

    @Test
    fun `connect that hangs is given up`() = runTest {
        val setup = startBridge { hangs = true }
        pass(20_000)
        assertEquals(1, setup.phone.closed)
        setup.phone.hangs = false
        pass(1000)
        drive(setup.phone, seconds = 1)
        assertEquals(LIVE, setup.state.signal)
    }

    @Test
    fun `phone that restarted is live again`() = runTest {
        val setup = startBridge()
        drive(setup.phone, seconds = 20)
        setup.phone.drop()
        pass(500)
        setup.phone.uptimeAheadMs = -20_000 // Its uptime begins near 0 again.
        pass(500)
        drive(setup.phone, seconds = 1)
        assertEquals(LIVE, setup.state.signal)
        assertEquals(0L, setup.state.lastFix?.ageMs)
    }

    @Test
    fun `position that the map does not get is never live`() = runTest {
        val setup = startBridge()
        sink.result = SinkResult.NOT_ALLOWED
        repeat(5) {
            drive(setup.phone, seconds = 1)
            assertEquals(SinkResult.NOT_ALLOWED, setup.state.sink)
            assertEquals(WAITING, setup.state.signal)
            assertNull(setup.state.lastFix)
        }
        assertEquals(emptyList<String>(), logged.filter { "LIVE" in it })

        sink.result = SinkResult.OK
        drive(setup.phone, seconds = 1)
        assertEquals(SinkResult.OK, setup.state.sink)
        assertEquals(LIVE, setup.state.signal)
        assertEquals(FakePhone.FIX, setup.state.lastFix)
    }

    @Test
    fun `mock location taken away during the drive ends live, also without a link`() = runTest {
        val setup = startBridge()
        drive(setup.phone, seconds = 2)
        assertEquals(LIVE, setup.state.signal)
        sink.result = SinkResult.NOT_ALLOWED
        drive(setup.phone, seconds = 1)
        assertEquals(WAITING, setup.state.signal)

        setup.phone.reachable = false
        setup.phone.drop()
        runCurrent()
        assertEquals("not connected any more", NO_LINK, setup.state.signal)
    }

    @Test
    fun `mock location setting found out by the service counts too, but live needs a position that got through`() = runTest {
        val setup = startBridge()
        drive(setup.phone, seconds = 2)
        setup.bridge.onSink(SinkResult.NOT_ALLOWED)
        assertEquals(WAITING, setup.state.signal)

        setup.bridge.onSink(SinkResult.OK)
        assertEquals(SinkResult.OK, setup.state.sink)
        assertEquals(WAITING, setup.state.signal)
        drive(setup.phone, seconds = 1)
        assertEquals(LIVE, setup.state.signal)
    }

    @Test
    fun `night without the phone does not push the drive out of the log`() = runTest {
        val setup = startBridge { reachable = false }
        pass(8 * 3_600_000L)
        val tries = setup.phone.triesAtMs.size
        assertEquals(logged.toString(), 1, logged.size)

        setup.phone.reachable = true
        pass(15_000)
        assertEquals("connected after $tries failed calls", logged[1])
    }
}
