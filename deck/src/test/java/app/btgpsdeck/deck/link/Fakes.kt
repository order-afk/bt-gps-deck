package app.btgpsdeck.deck.link

import android.os.SystemClock
import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.Frame
import app.btgpsdeck.core.FrameEncoder
import app.btgpsdeck.core.GpsState
import app.btgpsdeck.deck.LocationSink
import app.btgpsdeck.deck.SinkResult
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import java.io.IOException

/** A phone that the test can switch on and off, and that sends what the test tells it to. */
class FakePhone(private val scope: TestScope) : PhoneTransport {
    var reachable = true

    /** Like a connect call that never comes back. */
    var hangs = false

    /** When the deck tried to connect. */
    val triesAtMs = mutableListOf<Long>()
    val closed get() = connections.count { it.isClosed }
    private val connections = mutableListOf<Connection>()

    /** The phone's uptime differs from the deck's by a fixed amount. */
    var uptimeAheadMs = 5_000_000L
    private var seq = 0L

    override fun open() = Connection().also(connections::add)

    /** Sends a position that leaves the phone [heldUpMs] before it arrives. */
    fun sendPosition(fix: Fix = FIX, heldUpMs: Long = 0) = send(Frame.Position(seq++, sentAt(heldUpMs), fix))

    fun sendHeartbeat(gps: GpsState = GpsState.FIXED) = send(Frame.Heartbeat(seq++, sentAt(0), gps))

    fun send(frame: Frame) = sendBytes(FrameEncoder.encode(frame))

    fun sendBytes(bytes: ByteArray) {
        connections.last().incoming.trySend(bytes)
    }

    fun drop() {
        connections.last().incoming.close(IOException("bt socket closed, read return: -1"))
    }

    private fun sentAt(heldUpMs: Long) = scope.currentTime - heldUpMs + uptimeAheadMs

    inner class Connection : PhoneConnection {
        val incoming = Channel<ByteArray>(Channel.UNLIMITED)
        var isClosed = false

        override suspend fun connect() {
            triesAtMs += scope.currentTime
            if (hangs) awaitCancellation()
            if (!reachable) throw IOException("read failed, socket might closed or timeout, read ret: -1")
            seq = 0
        }

        override suspend fun read(buffer: ByteArray): Int {
            val bytes = incoming.receive()
            bytes.copyInto(buffer)
            return bytes.size
        }

        override fun close() {
            isClosed = true
        }
    }

    companion object {
        val FIX = Fix(41.0082, 28.9784, 40.5, 13.9f, 90f, 4.2f, 0)
    }
}

/** Always in reach, for tests that run on Robolectric's clock. */
class SendingPhone : PhoneTransport {
    private var incoming = Channel<ByteArray>(Channel.UNLIMITED)
    private var seq = 0L

    override fun open(): PhoneConnection {
        val mine = Channel<ByteArray>(Channel.UNLIMITED).also { incoming = it }
        return object : PhoneConnection {
            override suspend fun connect() = Unit

            override suspend fun read(buffer: ByteArray): Int = mine.receive().also { it.copyInto(buffer) }.size

            override fun close() = Unit
        }
    }

    fun sendPosition(speedMps: Float = 13.9f) {
        val frame = Frame.Position(seq++, SystemClock.elapsedRealtime(), FakePhone.FIX.copy(speedMps = speedMps))
        incoming.trySend(FrameEncoder.encode(frame))
    }
}

/** Remembers what the map app would have got. */
class FakeSink : LocationSink {
    class Published(val fix: Fix, val receivedAtMs: Long)

    val published = mutableListOf<Published>()
    var stops = 0
    var result = SinkResult.OK

    override fun publish(fix: Fix, receivedAtElapsedNanos: Long): SinkResult {
        published += Published(fix, receivedAtElapsedNanos / 1_000_000)
        return result
    }

    override fun stop() {
        stops++
    }
}
