package app.btgpsdeck.phone

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Application
import android.location.Location
import android.location.LocationManager
import android.location.LocationManager.GPS_PROVIDER
import android.os.Looper
import android.os.SystemClock
import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.GpsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class AndroidGpsTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val manager = shadowOf(app.getSystemService(LocationManager::class.java))
    private val fixes = mutableListOf<MeasuredFix>()
    private var serviceMayUseIt = true
    private val gps = AndroidGps(app, prepare = { serviceMayUseIt })

    private val requests get() = manager.getLocationRequests(GPS_PROVIDER)

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION, ACCESS_BACKGROUND_LOCATION)
        manager.setProviderEnabled(GPS_PROVIDER, true)
    }

    private fun measure(change: Location.() -> Unit = {}) {
        manager.simulateLocation(
            Location(GPS_PROVIDER).apply {
                latitude = 41.0082
                longitude = 28.9784
                accuracy = 4.2f
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                time = 1
                change()
            },
        )
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `asks for one fix per second and stops when told to`() {
        gps.start(fixes::add)
        gps.start(fixes::add)
        assertEquals(1000L, requests.single().intervalMillis)
        gps.stop()
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `searching turns into fixed and back when the fixes stay away`() {
        gps.start(fixes::add)
        assertEquals(GpsState.SEARCHING, gps.state())
        measure()
        assertEquals(GpsState.FIXED, gps.state())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(3001))
        assertEquals(GpsState.SEARCHING, gps.state())
    }

    @Test
    fun `GPS switched off and on again`() {
        gps.start(fixes::add)
        manager.setProviderEnabled(GPS_PROVIDER, false)
        assertEquals(GpsState.DISABLED, gps.state())
        manager.setProviderEnabled(GPS_PROVIDER, true)
        assertEquals(GpsState.SEARCHING, gps.state())
        measure()
        assertEquals(1, fixes.size)
    }

    @Test
    fun `while in use is not enough, and it starts by itself once it is allowed`() {
        shadowOf(app).denyPermissions(ACCESS_BACKGROUND_LOCATION)
        gps.start(fixes::add)
        assertEquals(GpsState.NO_PERMISSION, gps.state())
        assertTrue(requests.isEmpty())

        shadowOf(app).grantPermissions(ACCESS_BACKGROUND_LOCATION)
        assertEquals(GpsState.SEARCHING, gps.state())
        assertEquals(1, requests.size)
    }

    @Test
    fun `position that Android refuses to the service is reported as no permission`() {
        serviceMayUseIt = false
        gps.start(fixes::add)
        assertEquals(GpsState.NO_PERMISSION, gps.state())
        assertTrue(requests.isEmpty())
        serviceMayUseIt = true
        assertEquals(GpsState.SEARCHING, gps.state())
    }

    @Test
    fun `measured values are passed on and missing ones stay missing`() {
        gps.start(fixes::add)
        measure()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        measure {
            altitude = 40.5
            speed = 0f
            bearing = 90f
        }
        assertEquals(Fix(41.0082, 28.9784, null, null, null, 4.2f, 0), fixes[0].fix)
        assertEquals(Fix(41.0082, 28.9784, 40.5, 0f, 90f, 4.2f, 0), fixes[1].fix)
        assertEquals(SystemClock.elapsedRealtime(), fixes[1].measuredAtMs)
    }
}
