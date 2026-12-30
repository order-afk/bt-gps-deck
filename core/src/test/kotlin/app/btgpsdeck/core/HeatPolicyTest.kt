package app.btgpsdeck.core

import org.junit.Assert.assertEquals
import org.junit.Test

class HeatPolicyTest {
    @Test
    fun `warns from 45 degrees until it is below 43`() {
        val heat = HeatPolicy()
        val readings = listOf(430, 449, 450, 449, 430, 429, 430, 449, 450)
        assertEquals(
            listOf(false, false, true, true, true, false, false, false, true),
            readings.map(heat::onTemperature),
        )
    }
}
