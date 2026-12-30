package app.btgpsdeck.deck.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeTextTest {
    @Test
    fun `is written like the clock`() {
        val expected = mapOf(0L to "0.00", 9_999L to "0.09", 72_000L to "1.12", 3_599_000L to "59.59", 3_765_000L to "1.02.45")
        assertEquals(expected, expected.mapValues { timeText(it.key) })
    }
}
