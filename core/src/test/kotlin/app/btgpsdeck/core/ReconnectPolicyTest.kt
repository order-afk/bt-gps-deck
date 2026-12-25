package app.btgpsdeck.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ReconnectPolicyTest {
    @Test
    fun `delays grow to fifteen seconds and stay there`() {
        assertEquals(
            listOf(1000L, 2000L, 4000L, 8000L, 15_000L, 15_000L),
            (0..5).map(ReconnectPolicy::delayMs),
        )
        assertEquals(15_000L, ReconnectPolicy.delayMs(Int.MAX_VALUE))
    }
}
