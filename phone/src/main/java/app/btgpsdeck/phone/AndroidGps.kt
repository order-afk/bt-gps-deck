package app.btgpsdeck.phone

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationManager.GPS_PROVIDER
import android.location.LocationRequest
import android.os.SystemClock
import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.GpsState
import app.btgpsdeck.core.SignalMonitor

/**
 * The phone's real GPS, once per second. [prepare] runs before every request and says whether the service may use the
 * position now.
 */
class AndroidGps(private val context: Context, private val prepare: () -> Boolean) : Gps {
    private val manager = context.getSystemService(LocationManager::class.java)
    private val listener = LocationListener(::onLocation)
    private var receiver: ((MeasuredFix) -> Unit)? = null
    private var requested = false
    private var lastFixAtMs: Long? = null

    override fun start(onFix: (MeasuredFix) -> Unit) {
        receiver = onFix
        state()
    }

    override fun stop() {
        if (requested) manager.removeUpdates(listener)
        requested = false
        receiver = null
        lastFixAtMs = null
    }

    /** Also makes the request as soon as the user has allowed it, so nobody has to restart anything. */
    override fun state(): GpsState = when {
        !context.mayUseLocation() -> GpsState.NO_PERMISSION
        !manager.isProviderEnabled(GPS_PROVIDER) -> GpsState.DISABLED
        !requested && !request() -> GpsState.NO_PERMISSION
        isFresh() -> GpsState.FIXED
        else -> GpsState.SEARCHING
    }

    @SuppressLint("MissingPermission") // Only called when mayUseLocation.
    private fun request(): Boolean {
        if (!prepare()) return false
        val everySecond = LocationRequest.Builder(1000).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build()
        manager.requestLocationUpdates(GPS_PROVIDER, everySecond, context.mainExecutor, listener)
        requested = true
        return true
    }

    private fun isFresh() =
        lastFixAtMs?.let { SystemClock.elapsedRealtime() - it <= SignalMonitor.WARNING_AFTER_MS } == true

    private fun onLocation(location: Location) {
        // Without an accuracy nobody can tell how far to trust it.
        if (!location.hasAccuracy()) return
        val measuredAtMs = location.elapsedRealtimeNanos / 1_000_000
        lastFixAtMs = measuredAtMs
        receiver?.invoke(MeasuredFix(location.toFix(), measuredAtMs))
    }
}

private fun Location.toFix() = Fix(
    latitude = latitude,
    longitude = longitude,
    altitudeM = if (hasAltitude()) altitude else null,
    speedMps = if (hasSpeed()) speed else null,
    bearingDeg = if (hasBearing()) bearing else null,
    accuracyM = accuracy,
    ageMs = 0,
)
