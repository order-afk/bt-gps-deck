package app.btgpsdeck.core

/**
 * Decides when a car that lost its power counts as parked. Only power that was there can go, so a tablet that is used
 * on battery from the start never counts down. Times are milliseconds on a clock that never jumps. Not thread safe.
 */
class ParkPolicy {
    private var hadPower = false
    private var goneAtMs: Long? = null

    /** Saying the same thing again changes nothing. */
    fun onPower(connected: Boolean, nowMs: Long) {
        if (connected) {
            goneAtMs = null
        } else if (hadPower) {
            goneAtMs = nowMs
        }
        hadPower = connected
    }

    /** The driver wants to go on without power. */
    fun onCancel() {
        goneAtMs = null
    }

    /** Null: not counting down. 0: stop now. */
    fun remainingMs(nowMs: Long): Long? = goneAtMs?.let { (it + COUNTDOWN_MS - nowMs).coerceAtLeast(0) }

    companion object {
        const val COUNTDOWN_MS = 30_000L
    }
}
