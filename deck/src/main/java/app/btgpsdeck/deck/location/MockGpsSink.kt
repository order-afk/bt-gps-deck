package app.btgpsdeck.deck.location

import android.annotation.SuppressLint
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.location.LocationManager.GPS_PROVIDER
import app.btgpsdeck.core.Fix
import app.btgpsdeck.deck.LocationSink
import app.btgpsdeck.deck.SinkResult
import java.io.Closeable

/** Plays the tablet's missing GPS. Every app that listens to the `gps` provider gets the phone's position. */
class MockGpsSink(
    private val locationManager: LocationManager,
    private val wallClockMs: () -> Long = System::currentTimeMillis,
) : LocationSink, Closeable {

    /**
     * Adds the provider without a position. Organic Maps looks for providers only once, when it starts, so this has to
     * happen before the map is opened and not with the first position.
     */
    fun open(): SinkResult = ifAllowed(::addProvider)

    override fun publish(fix: Fix, receivedAtElapsedNanos: Long): SinkResult {
        val location = Location(GPS_PROVIDER).apply {
            latitude = fix.latitude
            longitude = fix.longitude
            accuracy = fix.accuracyM
            fix.altitudeM?.let { altitude = it }
            fix.speedMps?.let { speed = it }
            fix.bearingDeg?.let { bearing = it }
            time = wallClockMs() - fix.ageMs
            elapsedRealtimeNanos = receivedAtElapsedNanos - fix.ageMs * 1_000_000
        }
        return ifAllowed {
            try {
                locationManager.setTestProviderLocation(GPS_PROVIDER, location)
            } catch (_: IllegalArgumentException) {
                // Not added yet, or taken away by another app.
                addProvider()
                locationManager.setTestProviderLocation(GPS_PROVIDER, location)
            }
        }
    }

    /**
     * The provider stays and says nothing, like a real GPS in a tunnel. Removing it would make Organic Maps stop
     * listening until somebody opens it again.
     */
    override fun stop() = Unit

    /** Removes the provider at the end of the drive. */
    override fun close() {
        ifAllowed {
            try {
                locationManager.removeTestProvider(GPS_PROVIDER)
            } catch (_: IllegalArgumentException) {
                // It was not there.
            }
        }
    }

    // Lint wants the constants of ProviderProperties. They have the same values, but that class is newer than API 29.
    @SuppressLint("WrongConstant")
    @Suppress("DEPRECATION")
    private fun addProvider() {
        try {
            // The newer form with ProviderProperties does not exist on API 29.
            locationManager.addTestProvider(
                GPS_PROVIDER,
                /* requiresNetwork = */ false,
                /* requiresSatellite = */ true,
                /* requiresCell = */ false,
                /* hasMonetaryCost = */ false,
                /* supportsAltitude = */ true,
                /* supportsSpeed = */ true,
                /* supportsBearing = */ true,
                Criteria.POWER_HIGH,
                Criteria.ACCURACY_FINE,
            )
        } catch (_: IllegalArgumentException) {
            // It outlives our process, so it is still there if the system killed us. Adding it anew would interrupt the map.
        }
        locationManager.setTestProviderEnabled(GPS_PROVIDER, true)
    }

    private fun ifAllowed(action: () -> Unit): SinkResult = try {
        action()
        if (locationManager.isLocationEnabled) SinkResult.OK else SinkResult.LOCATION_OFF
    } catch (_: SecurityException) {
        SinkResult.NOT_ALLOWED
    }
}
