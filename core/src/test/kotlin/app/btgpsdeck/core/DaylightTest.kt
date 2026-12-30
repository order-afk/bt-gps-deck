package app.btgpsdeck.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.OffsetDateTime
import kotlin.math.abs

class DaylightTest {
    private fun sun(time: String, latitude: Double = 41.01, longitude: Double = 28.98) =
        sunAt(latitude, longitude, OffsetDateTime.parse(time).toInstant().toEpochMilli())

    /** The upper edge of the sun touches the horizon at -0.833°, as the air bends its light. */
    private fun night(time: String, latitude: Double = 41.01, longitude: Double = 28.98) =
        sun(time, latitude, longitude).heightDeg < -0.833

    @Test
    fun `follows sunrise and sunset in Istanbul on the longest and the shortest day`() {
        // About 05:32 and 20:39 in June, 08:25 and 17:38 in December.
        val expected = mapOf(
            "2026-06-21T05:25+03:00" to true,
            "2026-06-21T05:40+03:00" to false,
            "2026-06-21T20:32+03:00" to false,
            "2026-06-21T20:47+03:00" to true,
            "2026-12-21T08:18+03:00" to true,
            "2026-12-21T08:33+03:00" to false,
            "2026-12-21T17:31+03:00" to false,
            "2026-12-21T17:46+03:00" to true,
        )
        assertEquals(expected, expected.mapValues { night(it.key) })
    }

    @Test
    fun `depends on the place, not only on the time`() {
        // Hakkari, in the far east, is dark while Edirne still has light.
        assertEquals(true, night("2026-12-21T17:15+03:00", 37.57, 43.74))
        assertEquals(false, night("2026-12-21T17:15+03:00", 41.68, 26.56))
    }

    @Test
    fun `is highest at solar noon, and on the other side of it in the afternoon`() {
        // Istanbul is 41.01° north and the sun stands 23.44° north in June, so 90 - 41.01 + 23.44.
        val noon = sun("2026-06-21T13:06+03:00")
        assertEquals(72.4, noon.heightDeg, 0.5)
        assertEquals(0.0, noon.hourDeg, 1.0)
        assertEquals(-45.0, sun("2026-06-21T10:06+03:00").hourDeg, 1.0)
        assertEquals(45.0, sun("2026-06-21T16:06+03:00").hourDeg, 1.0)
        assertEquals(180.0, abs(sun("2026-06-22T01:06+03:00").hourDeg), 1.0)
    }

    @Test
    fun `light is low around sunrise and sunset, and night only when it is really dark`() {
        assertEquals(Light.DAY, Sun(8.0, 0.0).light)
        assertEquals(Light.LOW, Sun(7.9, 0.0).light)
        assertEquals(Light.LOW, Sun(-4.0, 0.0).light)
        assertEquals(Light.NIGHT, Sun(-4.1, 0.0).light)
    }
}
