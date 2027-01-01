package app.btgpsdeck.phone

import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.Frame
import app.btgpsdeck.core.FrameDecoder
import app.btgpsdeck.core.GpsState
import app.btgpsdeck.core.ReconnectPolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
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
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SenderTest {
    private val listener = FakeListener()
    private val gps = FakeGps()

    private lateinit var sender: Sender

    /** The service, its wake lock and its notification live exactly as long as this job. */
    private fun TestScope.startSender(): Job {
        sender = Sender(listener, gps, { currentTime }, log = {})
        return backgroundScope.launch { sender.run() }.also { runCurrent() }
    }

    private fun TestScope.pass(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    private fun TestScope.connect() = FakeTablet().also {
        listener.calls.trySend(it)
        runCurrent()
    }

    @Test
    fun `without a tablet it gives up within 30 seconds and never asks for a position`() = runTest {
        val job = startSender()
        // Long enough for the deck's slowest retry, which may be what woke the phone.
        pass(ReconnectPolicy.delayMs(Int.MAX_VALUE) + 5000)
        assertTrue(job.isActive)
        pass(10_000)
        assertTrue(job.isCompleted)
        assertEquals(0, gps.starts)
        assertTrue(listener.isClosed)
    }

    @Test
    fun `another sign of the tablet makes it wait longer`() = runTest {
        val job = startSender()
        pass(20_000)
        sender.keepListening()
        pass(20_000)
        assertTrue(job.isActive)
        pass(10_000)
        assertTrue(job.isCompleted)
    }

    @Test
    fun `connected tablet gets a heartbeat every second and every fix at once`() = runTest {
        startSender()
        pass(300)
        val tablet = connect()
        assertTrue(gps.isRunning)
        gps.state = GpsState.SEARCHING
        pass(1000)
        gps.state = GpsState.FIXED
        pass(250)
        gps.send(FIX, measuredAtMs = currentTime - 40)
        pass(750)

        assertEquals(
            listOf(
                Frame.Heartbeat(0, 300, GpsState.FIXED),
                Frame.Heartbeat(1, 1300, GpsState.SEARCHING),
                Frame.Position(2, 1550, FIX.copy(ageMs = 40)),
                Frame.Heartbeat(3, 2300, GpsState.FIXED),
            ),
            tablet.frames(),
        )
    }

    @Test
    fun `GPS switched off or no longer permitted is in the next heartbeat`() = runTest {
        startSender()
        val tablet = connect()
        for (state in listOf(GpsState.DISABLED, GpsState.NO_PERMISSION)) {
            gps.state = state
            pass(1000)
            assertEquals(state, (tablet.frames().last() as Frame.Heartbeat).gps)
        }
    }

    @Test
    fun `steady 1 Hz positions suppress redundant heartbeats after initial connect`() = runTest {
        startSender()
        val tablet = connect()
        // Initial connect always sends one heartbeat.
        assertEquals(listOf(Frame.Heartbeat(0, 0, GpsState.FIXED)), tablet.frames())

        pass(500)
        repeat(5) { i ->
            gps.send(FIX.copy(altitudeM = i.toDouble()), measuredAtMs = currentTime)
            pass(1000)
        }

        val frames = tablet.frames()
        assertEquals(1, frames.filterIsInstance<Frame.Heartbeat>().size)
        assertEquals(5, frames.filterIsInstance<Frame.Position>().size)
    }

    @Test
    fun `gps state transition emits heartbeat immediately even while positions are flowing`() = runTest {
        startSender()
        val tablet = connect()
        pass(500)
        gps.send(FIX, measuredAtMs = currentTime)
        pass(1000)
        gps.send(FIX, measuredAtMs = currentTime)
        // Still within 1000 ms of the last position, GPS state changes.
        gps.state = GpsState.DISABLED
        pass(500)

        val last = tablet.frames().last() as Frame.Heartbeat
        assertEquals(GpsState.DISABLED, last.gps)
    }

    @Test
    fun `silence longer than one second resumes 1 Hz heartbeats`() = runTest {
        startSender()
        val tablet = connect()
        pass(500)
        gps.send(FIX, measuredAtMs = currentTime)
        pass(1000)
        gps.send(FIX, measuredAtMs = currentTime)
        runCurrent()
        val beforeSilence = tablet.frames().filterIsInstance<Frame.Heartbeat>().size
        assertEquals(1, beforeSilence)

        // Position at t=1500; t=2000 is within 1000 ms (suppressed), t=3000 & t=4000 are >1000 ms silent.
        pass(2500)
        val afterSilence = tablet.frames().filterIsInstance<Frame.Heartbeat>()
        assertEquals(listOf(0L, 3000L, 4000L), afterSilence.map { it.sentAtMs })
    }

    @Test
    fun `everything stops within 30 seconds after the tablet is gone`() = runTest {
        val job = startSender()
        val tablet = connect()
        pass(3_600_000)
        assertTrue(job.isActive)
        tablet.gone.complete(Unit)
        pass(30_000)
        assertFalse(gps.isRunning)
        assertTrue(job.isCompleted)
        assertTrue(tablet.isClosed)
        assertTrue(listener.isClosed)
    }

    @Test
    fun `short drop does not restart the GPS`() = runTest {
        startSender()
        val first = connect()
        pass(5000)
        first.gone.complete(Unit)
        pass(15_000)
        assertTrue(gps.isRunning)
        val second = connect()
        gps.send(FIX, measuredAtMs = currentTime)
        runCurrent()
        assertEquals(1, gps.requests)
        assertEquals("numbers start again", 0L, second.frames().first().seq)
        assertEquals(1, second.frames().filterIsInstance<Frame.Position>().size)
        pass(60_000)
        assertTrue(gps.isRunning)
    }

    @Test
    fun `write that fails counts as a tablet that is gone`() = runTest {
        val job = startSender()
        val tablet = connect()
        tablet.writeError = IOException("Broken pipe")
        pass(1000)
        assertTrue(tablet.isClosed)
        assertTrue(job.isActive)
        val next = connect()
        assertEquals(1, next.frames().size)
    }

    @Test
    fun `new call replaces one that never noticed its end`() = runTest {
        startSender()
        val stuck = connect()
        val fresh = connect()
        assertTrue(stuck.isClosed)
        gps.send(FIX, measuredAtMs = currentTime)
        runCurrent()
        assertEquals(2, fresh.frames().size)
    }

    @Test
    fun `Bluetooth switched off ends everything at once`() = runTest {
        val job = startSender()
        val tablet = connect()
        listener.calls.close(IOException("bt socket closed"))
        tablet.gone.complete(Unit)
        runCurrent()
        assertTrue(job.isCompleted)
        assertFalse(gps.isRunning)
        assertTrue(tablet.isClosed)
    }

    @Test
    fun `positions do not pile up while Bluetooth is blocked`() = runTest {
        startSender()
        val tablet = connect()
        tablet.blocked = CompletableDeferred()
        for (second in 1..10L) {
            pass(1000)
            gps.send(FIX.copy(altitudeM = second.toDouble()), measuredAtMs = currentTime)
        }
        val before = tablet.frames().size
        tablet.blocked?.complete(Unit)
        tablet.blocked = null
        runCurrent()
        val positions = tablet.frames().drop(before).filterIsInstance<Frame.Position>()
        assertEquals("only the newest", 10.0, positions.last().fix.altitudeM)
        assertTrue("${positions.size} positions", positions.size <= 2)
        assertEquals("the age is taken when it is really sent", 0L, positions.last().fix.ageMs)
    }

    @Test
    fun `stopping the service in the middle of a drive releases everything`() = runTest {
        val job = startSender()
        val tablet = connect()
        job.cancel()
        runCurrent()
        assertFalse(gps.isRunning)
        assertTrue(tablet.isClosed)
        assertTrue(listener.isClosed)
    }

    private companion object {
        val FIX = Fix(41.0082, 28.9784, 40.5, 13.9f, 90f, 4.2f, 0)
    }
}

class FakeListener : TabletListener {
    val calls = Channel<TabletConnection>(Channel.UNLIMITED)
    var isClosed = false

    override suspend fun accept() = calls.receive()

    override fun close() {
        isClosed = true
    }
}

class FakeTablet : TabletConnection {
    val gone = CompletableDeferred<Unit>()
    var isClosed = false
    var writeError: IOException? = null
    var blocked: CompletableDeferred<Unit>? = null
    private val received = mutableListOf<Byte>()

    override suspend fun write(bytes: ByteArray) {
        blocked?.await()
        writeError?.let { throw it }
        received += bytes.toList()
    }

    override suspend fun awaitClosed() = gone.await()

    override fun close() {
        isClosed = true
    }

    fun frames(): List<Frame> = FrameDecoder().feed(received.toByteArray())
}

class FakeGps : Gps {
    var state = GpsState.FIXED
    var starts = 0
    var requests = 0
    var isRunning = false
    private var receiver: ((MeasuredFix) -> Unit)? = null

    override fun start(onFix: (MeasuredFix) -> Unit) {
        starts++
        if (!isRunning) requests++
        isRunning = true
        receiver = onFix
    }

    override fun stop() {
        isRunning = false
        receiver = null
    }

    override fun state() = state

    fun send(fix: Fix, measuredAtMs: Long) {
        receiver?.invoke(MeasuredFix(fix, measuredAtMs))
    }
}
