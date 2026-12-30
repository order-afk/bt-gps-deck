package app.btgpsdeck.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.OffsetDateTime

class DaylightTest {
    private fun night(time: String, latitude: Double = 41.01, longitude: Double = 28.98) =
        isNight(latitude, longitude, OffsetDateTime.parse(time).toInstant().toEpochMilli())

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
}
