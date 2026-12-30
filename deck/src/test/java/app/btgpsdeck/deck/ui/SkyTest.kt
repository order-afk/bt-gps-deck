package app.btgpsdeck.deck.ui

import app.btgpsdeck.core.Sun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyTest {
    @Test
    fun `sun and moon never get behind the speed or the clock`() {
        // 1280 is the tablet, the wider one is what is left when its bars stay on the screen.
        for (width in listOf(1280f, 1480f)) for (height in -90..90) for (hour in -180..180 step 5) {
            val disc = discOf(Sun(height.toDouble(), hour.toDouble()), width)
            val name = "$height° high at $hour° on $width"
            assertTrue("$name: behind the speed", disc.x - disc.radius > 660)
            val underClock = disc.y - disc.radius > 128
            assertTrue("$name: behind the clock", underClock || disc.x + disc.radius < width - 290)
        }
    }

    @Test
    fun `sun rises on the left, climbs, and sets behind the mountains on the right`() {
        val day = listOf(Sun(1.0, -88.0), Sun(30.0, -50.0), Sun(60.0, 0.0), Sun(30.0, 50.0), Sun(1.0, 88.0))
            .map { discOf(it, 1280f) }
        assertTrue(day.zipWithNext().all { (a, b) -> a.x < b.x })
        assertTrue(day[0].y > day[1].y && day[1].y > day[2].y && day[3].y < day[4].y)
        assertTrue("half behind the mountains", day[4].y in 340f..420f)
    }

    /** On 4:3 the sky is 672 high instead of 512, and the mountains are drawn as much higher. */
    @Test
    fun `sun goes down with the mountains on a higher screen`() {
        val setting = discOf(Sun(1.0, 88.0), 1280f)
        assertEquals("as drawn on the T8", setting.y, setting.inSkyOf(512f).y, 0.01f)
        assertEquals(setting.y * 672 / 512, setting.inSkyOf(672f).y, 0.01f)
    }
}
