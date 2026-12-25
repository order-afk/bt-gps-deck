package app.btgpsdeck.core

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val MAX_SPEED_MPS = 70.0
private const val AGREEING_FIXES = 3
private const val SEND_INTERVAL_MS = 1000L
private const val EARTH_RADIUS_M = 6_371_000.0

/** Drops positions that the car cannot have reached. Not thread safe. */
class JumpFilter {
    private class Seen(val fix: Fix, val measuredAtMs: Long)

    private var lastGood: Seen? = null
    private var lastDropped: Seen? = null

    /** Dropped fixes in a row that agree with each other, up to and including [lastDropped]. */
    private var agreeing = 0

    /** False: do not show or publish [fix], which arrived at [nowMs]. */
    fun accept(fix: Fix, nowMs: Long): Boolean {
        val seen = Seen(fix, fix.measuredAtMs(nowMs))
        val good = lastGood
        if (good == null || nowMs - good.measuredAtMs > SignalMonitor.LOST_AFTER_MS || reachable(good, seen)) {
            return pass(seen)
        }
        val dropped = lastDropped
        // The phone may send its last fix again while the GPS is silent. That is no second opinion.
        if (dropped != null && fix.copy(ageMs = dropped.fix.ageMs) == dropped.fix) return false
        agreeing = if (dropped != null && reachable(dropped, seen)) agreeing + 1 else 1
        lastDropped = seen
        return if (agreeing >= AGREEING_FIXES) pass(seen) else false
    }

    private fun pass(seen: Seen): Boolean {
        lastGood = seen
        lastDropped = null
        agreeing = 0
        return true
    }

    private fun reachable(from: Seen, to: Seen): Boolean {
        // The phone sends one fix per second, but Bluetooth can hold several up and deliver them together.
        // They then seem to be milliseconds apart, so anything under a second counts as a full one.
        val elapsedMs = (to.measuredAtMs - from.measuredAtMs).coerceAtLeast(SEND_INTERVAL_MS)
        return distanceM(from.fix, to.fix) <= MAX_SPEED_MPS * elapsedMs / 1000
    }
}

/** Haversine distance on a sphere, which is accurate to 0.5 %. */
private fun distanceM(a: Fix, b: Fix): Double {
    val latitudeA = Math.toRadians(a.latitude)
    val latitudeB = Math.toRadians(b.latitude)
    val halfLatitude = (latitudeB - latitudeA) / 2
    val halfLongitude = Math.toRadians(b.longitude - a.longitude) / 2
    val h = sin(halfLatitude).pow(2) + cos(latitudeA) * cos(latitudeB) * sin(halfLongitude).pow(2)
    return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceAtMost(1.0)))
}
