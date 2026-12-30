package app.btgpsdeck.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ParkPolicyTest {
    private val park = ParkPolicy().apply { onPower(true, 0) }

    @Test
    fun `counts down for 30 seconds from the moment the power goes`() {
        assertNull(park.remainingMs(0))
        park.onPower(false, 0)
        assertEquals(30_000L, park.remainingMs(0))
        assertEquals(1L, park.remainingMs(29_999))
        assertEquals(0L, park.remainingMs(30_000))
        assertEquals("a late look still says stop", 0L, park.remainingMs(90_000))
    }

    @Test
    fun `power that comes back while the engine starts cancels it`() {
        park.onPower(false, 0)
        park.onPower(true, 5000)
        assertNull(park.remainingMs(5000))
        assertNull(park.remainingMs(60_000))
        park.onPower(false, 60_000)
        assertEquals("the next time counts in full again", 30_000L, park.remainingMs(60_000))
    }

    @Test
    fun `hearing again that the power is gone does not start it over`() {
        park.onPower(false, 0)
        park.onPower(false, 20_000)
        assertEquals(10_000L, park.remainingMs(20_000))
    }

    @Test
    fun `after a cancel it waits until the power has returned and gone again`() {
        park.onPower(false, 0)
        park.onCancel()
        assertNull(park.remainingMs(1000))
        park.onPower(false, 2000)
        assertNull(park.remainingMs(2000))
        park.onPower(true, 3000)
        park.onPower(false, 4000)
        assertEquals(30_000L, park.remainingMs(4000))
    }

    @Test
    fun `on battery from the start there is no power to lose`() {
        val onBattery = ParkPolicy()
        onBattery.onPower(false, 0)
        assertNull(onBattery.remainingMs(60_000))
    }
}
