package app.btgpsdeck.core

/** Only [LIVE] and [WARNING] have a position that may be shown or published. */
enum class SignalState {
    /** Not connected, and no position that is still fresh. */
    NO_LINK,

    /** Connected, but this connection has not brought a position yet. */
    WAITING,
    LIVE,
    WARNING,

    /** Connected, but the last position is too old to use. */
    LOST,
}

/**
 * Says how far the driver can trust the last position. Times are milliseconds on the deck's own clock, which must
 * keep counting while the device sleeps: `SystemClock.elapsedRealtime()`. Not thread safe.
 */
class SignalMonitor {
    private var connected = false
    private var measuredAtMs: Long? = null

    /** The last position of this connection. Null until one arrives, as the sender may count from 0 again. */
    private var lastSeq: Long? = null

    /**
     * Arrival time minus sending time of the fastest frame of this connection. The two clocks differ by an unknown but
     * fixed amount, so this number means nothing by itself. A frame above it was held up by the difference.
     */
    private var fastestDeliveryMs: Long? = null

    /** Call it once nothing more can arrive from the old connection, whose higher numbers would block the new ones. */
    fun onConnected(nowMs: Long) {
        connected = true
        lastSeq = null
        fastestDeliveryMs = null
    }

    /**
     * How much longer [frame] was stuck in Bluetooth than the fastest frame of this connection. It is part of the age of
     * a position. The first frame has nothing to be compared with and gets 0.
     */
    fun extraDeliveryMs(frame: Frame, nowMs: Long): Long {
        val deliveryMs = nowMs - frame.sentAtMs
        val fastest = fastestDeliveryMs
        if (fastest != null && deliveryMs >= fastest) return deliveryMs - fastest
        // Everything before this frame was slower than it seemed, so the last position is older too.
        if (fastest != null && lastSeq != null) measuredAtMs = measuredAtMs?.minus(fastest - deliveryMs)
        fastestDeliveryMs = deliveryMs
        return 0
    }

    /** Leave out positions that [JumpFilter] dropped. Otherwise the state is about a position nobody gets to see. */
    fun onFrame(frame: Frame, nowMs: Long) {
        val extraMs = extraDeliveryMs(frame, nowMs)
        if (frame !is Frame.Position) return
        if (lastSeq?.let { frame.seq <= it } == true) return
        lastSeq = frame.seq
        measuredAtMs = frame.fix.olderBy(extraMs).measuredAtMs(nowMs)
    }

    fun onDisconnected(nowMs: Long) {
        connected = false
    }

    fun stateAt(nowMs: Long): SignalState {
        val ageMs = measuredAtMs?.let { nowMs - it }
        return when {
            ageMs != null && ageMs <= WARNING_AFTER_MS -> SignalState.LIVE
            ageMs != null && ageMs <= LOST_AFTER_MS -> SignalState.WARNING
            !connected -> SignalState.NO_LINK
            lastSeq == null -> SignalState.WAITING
            else -> SignalState.LOST
        }
    }

    /** When [stateAt] changes if nothing else happens. Null: not until a new frame, connect or disconnect. */
    fun nextChangeAt(nowMs: Long): Long? =
        measuredAtMs?.let { listOf(it + WARNING_AFTER_MS + 1, it + LOST_AFTER_MS + 1) }?.firstOrNull { it > nowMs }

    companion object {
        const val WARNING_AFTER_MS = 3000L
        const val LOST_AFTER_MS = 8000L
    }
}

/** The same fix, [ms] older. Every age above the limit is equally lost, so an absurd one must not overflow. */
fun Fix.olderBy(ms: Long): Fix {
    val limit = SignalMonitor.LOST_AFTER_MS + 1
    return copy(ageMs = ageMs.coerceIn(0, limit) + ms.coerceIn(0, limit))
}

/**
 * When a fix that arrives at [nowMs] was measured, on the deck's clock. Every age above the limit is equally
 * lost, so it is capped there: an absurd one must not overflow and look fresh.
 */
internal fun Fix.measuredAtMs(nowMs: Long): Long = nowMs - ageMs.coerceIn(0, SignalMonitor.LOST_AFTER_MS + 1)
