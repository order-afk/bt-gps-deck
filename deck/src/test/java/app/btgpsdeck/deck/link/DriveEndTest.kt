package app.btgpsdeck.deck.link

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveEndTest {
    private val driveEnd = DriveEnd()

    @Test
    fun `power in the car keeps the drive going, screen on or off`() {
        assertFalse(driveEnd.seemsOver(plugged = true, screenOn = true))
        assertFalse(driveEnd.seemsOver(plugged = true, screenOn = false))
    }

    @Test
    fun `power that goes away ends it, even with the map still on screen`() {
        driveEnd.seemsOver(plugged = true, screenOn = true)
        assertTrue(driveEnd.seemsOver(plugged = false, screenOn = true))
        assertFalse(driveEnd.seemsOver(plugged = true, screenOn = true))
    }

    @Test
    fun `on battery from the start it lasts as long as the screen is on`() {
        assertFalse(driveEnd.seemsOver(plugged = false, screenOn = true))
        assertTrue(driveEnd.seemsOver(plugged = false, screenOn = false))
        assertFalse(driveEnd.seemsOver(plugged = false, screenOn = true))
    }

    @Test
    fun `opening the deck after the power went away counts as a new start on battery`() {
        driveEnd.seemsOver(plugged = true, screenOn = true)
        driveEnd.onOpened()
        assertFalse(driveEnd.seemsOver(plugged = false, screenOn = true))
        assertTrue(driveEnd.seemsOver(plugged = false, screenOn = false))
    }
}
