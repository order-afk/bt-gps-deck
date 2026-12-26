package app.btgpsdeck.deck.location

import android.location.Location
import android.location.LocationManager
import android.location.LocationManager.GPS_PROVIDER
import app.btgpsdeck.core.Fix
import app.btgpsdeck.deck.SinkResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [TestProviders::class])
class MockGpsSinkTest {
    private val fix = Fix(41.0082, 28.9784, 40.5, 13.9f, 90f, 4.2f, ageMs = 0)
    private val sink = MockGpsSink(newLocationManager(), wallClockMs = { 1_800_000_000_000 })

    @Before
    fun setUp() = TestProviders.reset()

    @Test
    fun `position carries every measured value`() {
        assertEquals(SinkResult.OK, sink.publish(fix, receivedAtElapsedNanos = 90_000_000_000))
        val location = TestProviders.locations.single()
        assertEquals(GPS_PROVIDER, location.provider)
        assertEquals(41.0082, location.latitude, 0.0)
        assertEquals(28.9784, location.longitude, 0.0)
        assertEquals(40.5, location.altitude, 0.0)
        assertEquals(13.9f, location.speed)
        assertEquals(90f, location.bearing)
        assertEquals(4.2f, location.accuracy)
        assertEquals(1_800_000_000_000, location.time)
        assertEquals(90_000_000_000, location.elapsedRealtimeNanos)
    }

    @Test
    fun `missing values stay missing`() {
        sink.publish(fix.copy(altitudeM = null, speedMps = null, bearingDeg = null), 90_000_000_000)
        val location = TestProviders.locations.single()
        assertFalse(location.hasAltitude())
        assertFalse(location.hasSpeed())
        assertFalse(location.hasBearing())
        assertTrue(location.hasAccuracy())
    }

    @Test
    fun `age moves both clocks back`() {
        sink.publish(fix.copy(ageMs = 2000), 90_000_000_000)
        val location = TestProviders.locations.single()
        assertEquals(88_000_000_000, location.elapsedRealtimeNanos)
        assertEquals(1_799_999_998_000, location.time)
    }

    @Test
    fun `not being the mock location app is a result, not a crash`() {
        TestProviders.allowed = false
        assertEquals(SinkResult.NOT_ALLOWED, sink.open())
        assertEquals(SinkResult.NOT_ALLOWED, sink.publish(fix, 1))
        sink.stop()
        sink.close()
    }

    @Test
    fun `losing and getting back the choice during a drive`() {
        assertEquals(SinkResult.OK, sink.publish(fix, 1))
        TestProviders.allowed = false
        assertEquals(SinkResult.NOT_ALLOWED, sink.publish(fix, 2))
        TestProviders.allowed = true
        assertEquals(SinkResult.OK, sink.publish(fix, 3))
        assertEquals(2, TestProviders.locations.size)
    }

    @Test
    fun `provider taken away by somebody else is added again`() {
        sink.publish(fix, 1)
        TestProviders.enabled = null
        assertEquals(SinkResult.OK, sink.publish(fix, 2))
        assertEquals(2, TestProviders.locations.size)
    }

    @Test
    fun `provider left over from a killed app is used as it is`() {
        sink.open()
        // Organic Maps gives up for good when its last provider goes away, so it must not even blink.
        val restarted = MockGpsSink(newLocationManager())
        assertEquals(SinkResult.OK, restarted.open())
        assertEquals(SinkResult.OK, restarted.publish(fix, 1))
        assertEquals(0, TestProviders.removals)
    }

    @Test
    fun `lost signal keeps the provider but nothing new arrives`() {
        sink.publish(fix, 1)
        sink.stop()
        assertEquals(true, TestProviders.enabled)
        assertEquals(1, TestProviders.locations.size)
    }

    @Test
    fun `end of the drive removes the provider`() {
        sink.open()
        sink.close()
        assertNull(TestProviders.enabled)
    }

    private fun newLocationManager(): LocationManager = RuntimeEnvironment.getApplication()
        .getSystemService(LocationManager::class.java)
}

/** The rules of API 29's LocationManagerService, which Robolectric's own shadow leaves out. */
@Implements(LocationManager::class)
class TestProviders {
    @Implementation
    protected fun isLocationEnabled() = locationOn

    @Implementation
    protected fun addTestProvider(
        name: String, network: Boolean, satellite: Boolean, cell: Boolean, cost: Boolean,
        altitude: Boolean, speed: Boolean, bearing: Boolean, power: Int, accuracy: Int,
    ) {
        checkAllowed()
        require(enabled == null) { "Provider \"$name\" already exists" }
        enabled = false
    }

    @Implementation
    protected fun setTestProviderEnabled(name: String, on: Boolean) {
        checkAllowed()
        requireNotNull(enabled) { "Provider \"$name\" unknown" }
        enabled = on
    }

    @Implementation
    protected fun setTestProviderLocation(name: String, location: Location) {
        checkAllowed()
        requireNotNull(enabled) { "Provider \"$name\" unknown" }
        locations += location
    }

    @Implementation
    protected fun removeTestProvider(name: String) {
        checkAllowed()
        requireNotNull(enabled) { "Provider \"$name\" unknown" }
        enabled = null
        removals++
    }

    private fun checkAllowed() {
        if (!allowed) throw SecurityException("app.btgpsdeck.deck from uid 10101 not allowed to perform MOCK_LOCATION")
    }

    companion object {
        var allowed = true

        /** The tablet's own switch for location. */
        var locationOn = true

        /** Null: there is no such provider. */
        var enabled: Boolean? = null
        var removals = 0
        val locations = mutableListOf<Location>()

        fun reset() {
            allowed = true
            locationOn = true
            enabled = null
            removals = 0
            locations.clear()
        }
    }
}
