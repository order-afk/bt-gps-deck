package app.btgpsdeck.phone

import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.Frame
import app.btgpsdeck.core.FrameEncoder
import app.btgpsdeck.core.GpsState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.Closeable
import java.io.IOException

/** Waits for the tablet's calls. Closing it also ends a call that was accepted. */
interface TabletListener : Closeable {
    /** Throws an IOException when Bluetooth goes off, and an IOException or SecurityException when it cannot listen. */
    suspend fun accept(): TabletConnection
}

/** Cancelling [write] or [awaitClosed] closes it. */
interface TabletConnection : Closeable {
    suspend fun write(bytes: ByteArray)

    /** Returns when the tablet is gone. */
    suspend fun awaitClosed()
}

/** [fix] was measured at [measuredAtMs] on this phone's `SystemClock.elapsedRealtime()`. Its own age is not used. */
class MeasuredFix(val fix: Fix, val measuredAtMs: Long)

interface Gps {
    /** Starts the request, or just changes who gets the fixes if it runs already. */
    fun start(onFix: (MeasuredFix) -> Unit)

    fun stop()

    /** Asked once per second while a tablet is connected. */
    fun state(): GpsState
}

/**
 * How long to wait for the tablet's next call. Longer than its slowest retry of 15 s plus the time a call takes, because
 * the call that wakes the phone always fails: nobody was listening yet. Shorter than the 30 s after which everything
 * must have stopped.
 */
private const val LISTEN_MS = 25_000L

private const val HEARTBEAT_MS = 1000L

/**
 * Sends positions to the tablet for as long as it is there. The GPS runs from the first call until nobody has called for
 * a while, so a short drop does not cost a new search for satellites. Not thread safe. [run] it only once.
 */
class Sender(
    private val listener: TabletListener,
    private val gps: Gps,
    private val elapsedMs: () -> Long,
    private val log: (String) -> Unit,
) {
    private var listenUntilMs = 0L
    private var stopping = false
    private val mutableConnected = MutableStateFlow(false)

    /** A tablet is on the line. */
    val connected: StateFlow<Boolean> = mutableConnected.asStateFlow()

    /** There was a new sign of the tablet, so a call may come. False: this run is already ending. */
    fun keepListening(): Boolean {
        if (stopping) return false
        listenUntilMs = elapsedMs() + LISTEN_MS
        return true
    }

    /** Returns when the tablet is gone, with the GPS off and everything closed. */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun run() {
        keepListening()
        try {
            // A new call ends the one before it, in case the phone did not notice that the tablet had left.
            calls().transformLatest { tablet ->
                if (tablet != null) serve(tablet)
                waitForNextCall()
                stopping = true
                emit(Unit)
            }.first()
            log("no tablet, going to sleep")
        } catch (e: IOException) {
            log("cannot listen: ${e.message}")
        } catch (e: SecurityException) {
            log("cannot listen: $e")
        } finally {
            stopping = true
            gps.stop()
            listener.close()
        }
    }

    /** Null first: nobody has called yet. */
    private fun calls() = channelFlow {
        send(null)
        while (true) send(listener.accept())
    }

    private suspend fun waitForNextCall() {
        while (true) {
            val leftMs = listenUntilMs - elapsedMs()
            if (leftMs <= 0) return
            delay(leftMs)
        }
    }

    private suspend fun serve(tablet: TabletConnection) {
        log("tablet connected")
        mutableConnected.value = true
        try {
            coroutineScope {
                // Only the newest fix is worth sending when Bluetooth was blocked for a while.
                val fixes = Channel<MeasuredFix>(Channel.CONFLATED)
                gps.start { fixes.trySend(it) }
                val writing = Mutex()
                var seq = 0L
                var lastHeartbeatGps: GpsState? = null
                var lastPositionSentAtMs: Long? = null
                launch {
                    while (true) {
                        writing.withLock {
                            val nowMs = elapsedMs()
                            val state = gps.state()
                            val stateChanged = state != lastHeartbeatGps
                            val silent = lastPositionSentAtMs?.let { nowMs - it > HEARTBEAT_MS } ?: true
                            if (stateChanged || silent) {
                                tablet.write(FrameEncoder.encode(Frame.Heartbeat(seq++, nowMs, state)))
                                lastHeartbeatGps = state
                            }
                        }
                        delay(HEARTBEAT_MS)
                    }
                }
                launch {
                    for (measured in fixes) {
                        writing.withLock {
                            val nowMs = elapsedMs()
                            val ageMs = (nowMs - measured.measuredAtMs).coerceAtLeast(0)
                            tablet.write(FrameEncoder.encode(Frame.Position(seq++, nowMs, measured.fix.copy(ageMs = ageMs))))
                            lastPositionSentAtMs = nowMs
                        }
                    }
                }
                tablet.awaitClosed()
                throw IOException("closed by the tablet")
            }
        } catch (e: IOException) {
            log("tablet gone: ${e.message}")
        } finally {
            tablet.close()
            mutableConnected.value = false
            keepListening()
        }
    }
}
