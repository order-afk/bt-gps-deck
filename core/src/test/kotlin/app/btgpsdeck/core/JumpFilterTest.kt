package app.btgpsdeck.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JumpFilterTest {
    private val filter = JumpFilter()

    @Test
    fun `first fix passes`() {
        assertTrue(filter.accept(fixAt(), 0))
    }

    @Test
    fun `60 metres per second passes`() {
        filter.accept(fixAt(), 0)
        assertTrue(filter.accept(fixAt(northM = 60.0), 1000))
    }

    @Test
    fun `80 metres per second is dropped`() {
        filter.accept(fixAt(), 0)
        assertFalse(filter.accept(fixAt(northM = 80.0), 1000))
    }

    @Test
    fun `speed is measured from the last good fix, not from the dropped one`() {
        filter.accept(fixAt(), 0)
        assertFalse(filter.accept(fixAt(northM = 5000.0), 1000))
        assertTrue(filter.accept(fixAt(northM = 40.0), 2000))
    }

    @Test
    fun `time between fixes includes their age when sent`() {
        filter.accept(fixAt(), 0)
        // Arrives 4 s later but was measured only 2 s later: 160 m is 80 m/s, not 40.
        assertFalse(filter.accept(fixAt(northM = 160.0, ageMs = 2000), 4000))
    }

    @Test
    fun `third of three agreeing fixes passes`() {
        filter.accept(fixAt(), 0)
        assertFalse(filter.accept(fixAt(northM = 5000.0), 1000))
        assertFalse(filter.accept(fixAt(northM = 5020.0), 2000))
        assertTrue(filter.accept(fixAt(northM = 5040.0), 3000))
        assertTrue(filter.accept(fixAt(northM = 5060.0), 4000))
    }

    @Test
    fun `three jumps that disagree stay dropped`() {
        filter.accept(fixAt(), 0)
        assertFalse(filter.accept(fixAt(northM = 5000.0), 1000))
        assertFalse(filter.accept(fixAt(northM = 9000.0), 2000))
        assertFalse(filter.accept(fixAt(northM = 5000.0), 3000))
    }

    @Test
    fun `outlier that the phone sends again does not confirm itself`() {
        filter.accept(fixAt(), 0)
        for (second in 1..8L) {
            val repeated = fixAt(northM = 500.0, ageMs = (second - 1) * 1000)
            assertFalse("after $second s", filter.accept(repeated, second * 1000))
        }
    }

    @Test
    fun `agreeing fixes must follow each other`() {
        filter.accept(fixAt(), 0)
        assertFalse(filter.accept(fixAt(northM = 5000.0), 1000))
        assertFalse(filter.accept(fixAt(northM = 5000.0), 2000))
        assertTrue(filter.accept(fixAt(), 3000))
        assertFalse(filter.accept(fixAt(northM = 5000.0), 4000))
    }

    @Test
    fun `any fix passes once the last good one is over 8 seconds old`() {
        filter.accept(fixAt(), 0)
        assertFalse(filter.accept(fixAt(northM = 90_000.0), 8000))
        assertTrue(filter.accept(fixAt(northM = 500_000.0), 8001))
    }

    @Test
    fun `fixes held up by Bluetooth and delivered together all pass`() {
        // 30 m/s, one fix per second. The link stalls, then three seconds arrive within 20 ms.
        filter.accept(fixAt(), 0)
        val arrivals = listOf(30.0 to 3000L, 60.0 to 3010L, 90.0 to 3020L, 120.0 to 4000L)
        assertEquals(
            listOf(true, true, true, true),
            arrivals.map { (northM, nowMs) -> filter.accept(fixAt(northM = northM), nowMs) },
        )
    }
}
