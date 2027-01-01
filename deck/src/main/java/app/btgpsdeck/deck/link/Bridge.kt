package app.btgpsdeck.deck.link

import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.Frame
import app.btgpsdeck.core.FrameDecoder
import app.btgpsdeck.core.JumpFilter
import app.btgpsdeck.core.ReconnectPolicy
import app.btgpsdeck.core.SignalMonitor
import app.btgpsdeck.core.SignalState
import app.btgpsdeck.core.olderBy
import app.btgpsdeck.deck.DeckState
import app.btgpsdeck.deck.LocationSink
import app.btgpsdeck.deck.SinkResult
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/** A phone out of range is refused after about 5 s. Longer than this, and the connect call itself is stuck. */
private const val CONNECT_LIMIT_MS = 20_000L

/**
 * The phone sends something every second. After this long without a frame its last position is lost anyway, so a new
 * connection can only help. It also wakes a phone app that the system froze or killed without closing the link.
 */
private const val SILENCE_LIMIT_MS = SignalMonitor.LOST_AFTER_MS

/**
 * Keeps calling the phone, and passes on the positions that can be trusted. [elapsedNanos] is
 * `SystemClock.elapsedRealtimeNanos()`. Not thread safe: use it from one thread, and [run] it only once.
 */
class Bridge(
    phoneName: String,
    private val transport: PhoneTransport,
    private val sink: LocationSink,
    private val elapsedNanos: () -> Long,
    private val log: (String) -> Unit,
) {
    private val mutableState = MutableStateFlow(DeckState(phoneName = phoneName))
    val state: StateFlow<DeckState> = mutableState.asStateFlow()

    private val monitor = SignalMonitor()
    private val jumpFilter = JumpFilter()
    private val stateMayChange = Channel<Unit>(Channel.CONFLATED)
    private val bluetoothOn = Channel<Unit>(Channel.CONFLATED)
    private var connected = false

    /** The map did not get the last position, or would not get the next one. */
    private var rejected = false
    private var lastFailure: String? = null
    private var failedCalls = 0

    /** Runs until it is cancelled. */
    suspend fun run(): Unit = coroutineScope {
        launch { followTheAge() }
        var attempt = 0
        while (true) {
            if (mutableState.value.bluetoothOff) {
                bluetoothOn.receive()
                attempt = 0
                continue
            }
            if (talkToPhone()) attempt = 0
            val waitMs = ReconnectPolicy.delayMs(attempt++)
            if (withTimeoutOrNull(waitMs) { bluetoothOn.receive() } != null) attempt = 0
        }
    }

    /** The tablet's own Bluetooth. Until somebody says otherwise it counts as on. */
    fun onBluetooth(on: Boolean) {
        if (on != mutableState.value.bluetoothOff) return
        log(if (on) "Bluetooth on" else "Bluetooth off")
        mutableState.value = mutableState.value.copy(bluetoothOff = !on)
        if (on) bluetoothOn.trySend(Unit) else bluetoothOn.tryReceive() // Ends the wait for the next try.
    }

    /** What the sink said without a position. OK only means that the next position is worth a try. */
    fun onSink(result: SinkResult) {
        setSink(result)
        if (result != SinkResult.OK) rejected = true
        updateSignal()
    }

    /** One connection, from the first try to the drop. True: it brought at least one good frame. */
    private suspend fun talkToPhone(): Boolean {
        var gotFrame = false
        var connection: PhoneConnection? = null
        try {
            connection = transport.open()
            withTimeoutOrNull(CONNECT_LIMIT_MS) { connection.connect() } ?: throw IOException("connect is stuck")
            log(if (failedCalls == 0) "connected" else "connected after $failedCalls failed calls")
            lastFailure = null
            failedCalls = 0
            bluetoothOn.tryReceive() // It is on, so an earlier notice must not cut a later wait short.
            connected = true
            monitor.onConnected(nowMs())
            refresh()

            val decoder = FrameDecoder()
            val buffer = ByteArray(1024)
            var lastFrameAtMs = nowMs()
            while (true) {
                val patienceMs = lastFrameAtMs + SILENCE_LIMIT_MS - nowMs()
                val length = withTimeoutOrNull(patienceMs) { connection.read(buffer) }
                    ?: throw IOException("phone is silent")
                if (length < 0) throw IOException("phone closed the connection")
                val arrivedAtNanos = elapsedNanos()
                for (frame in decoder.feed(buffer, length)) {
                    gotFrame = true
                    lastFrameAtMs = arrivedAtNanos.toMs()
                    onFrame(frame, arrivedAtNanos)
                }
            }
        } catch (e: IOException) {
            onFailure("${e.message}")
        } catch (e: SecurityException) {
            onFailure("$e")
        } finally {
            connection?.close()
            connected = false
            monitor.onDisconnected(nowMs())
            mutableState.value = mutableState.value.copy(phoneGps = null)
            refresh()
        }
        return gotFrame
    }

    /** The same reason is logged only once in a row. A night of failed calls would push the drive out of the log. */
    private fun onFailure(reason: String) {
        failedCalls++
        if (reason != lastFailure) log("no connection: $reason")
        lastFailure = reason
    }

    private fun onFrame(frame: Frame, arrivedAtNanos: Long) {
        val nowMs = arrivedAtNanos.toMs()
        when (frame) {
            is Frame.Heartbeat -> {
                val nextBefore = monitor.nextChangeAt(nowMs)
                monitor.onFrame(frame, nowMs)
                if (mutableState.value.phoneGps != frame.gps) {
                    log("phone GPS: ${frame.gps}")
                    mutableState.value = mutableState.value.copy(phoneGps = frame.gps)
                }
                if (monitor.nextChangeAt(nowMs) != nextBefore) refresh()
            }
            is Frame.Position -> {
                val nextBefore = monitor.nextChangeAt(nowMs)
                val fix = frame.fix.olderBy(monitor.extraDeliveryMs(frame, nowMs))
                if (jumpFilter.accept(fix, nowMs)) {
                    monitor.onFrame(frame, nowMs)
                    if (monitor.stateAt(nowMs).isUsable) {
                        publish(fix, arrivedAtNanos)
                    } else {
                        updateSignal()
                    }
                    stateMayChange.trySend(Unit)
                } else if (monitor.nextChangeAt(nowMs) != nextBefore) {
                    refresh()
                }
            }
        }
    }

    private fun publish(fix: Fix, arrivedAtNanos: Long) {
        val result = sink.publish(fix, arrivedAtNanos)
        val old = mutableState.value
        if (old.sink != result) log("mock location: $result")
        rejected = result != SinkResult.OK
        val signal = signalNow()
        val nextFix = fix.takeUnless { rejected }
        if (!signal.isUsable && nextFix != null) sink.stop()
        if (signal != old.signal) log("signal: ${old.signal} -> $signal")
        mutableState.value = old.copy(
            sink = result,
            signal = signal,
            lastFix = nextFix.takeIf { signal.isUsable },
        )
    }

    private fun setSink(result: SinkResult) {
        val old = mutableState.value
        if (old.sink != result) {
            log("mock location: $result")
            mutableState.value = old.copy(sink = result)
        }
    }

    /** A position gets old without any event, so something has to look at the right moment. */
    private suspend fun followTheAge() {
        while (true) {
            val nowMs = nowMs()
            when (val nextMs = monitor.nextChangeAt(nowMs)) {
                null -> stateMayChange.receive()
                else -> withTimeoutOrNull(nextMs - nowMs) { stateMayChange.receive() }
            }
            updateSignal()
        }
    }

    private fun refresh() {
        updateSignal()
        stateMayChange.trySend(Unit)
    }

    private fun updateSignal() {
        val old = mutableState.value
        val signal = signalNow()
        if (!signal.isUsable && old.lastFix != null) sink.stop()
        if (signal != old.signal) log("signal: ${old.signal} -> $signal")
        val nextFix = old.lastFix.takeIf { signal.isUsable }
        if (signal != old.signal || nextFix != old.lastFix) {
            mutableState.value = old.copy(signal = signal, lastFix = nextFix)
        }
    }

    /** The phone's position may be fresh, but it is not live for the driver when the map cannot follow it. */
    private fun signalNow(): SignalState {
        val signal = monitor.stateAt(nowMs())
        return when {
            !signal.isUsable || !rejected -> signal
            connected -> SignalState.WAITING
            else -> SignalState.NO_LINK
        }
    }

    private fun nowMs() = elapsedNanos().toMs()
}

private fun Long.toMs() = this / 1_000_000

private val SignalState.isUsable get() = this == SignalState.LIVE || this == SignalState.WARNING
