package app.btgpsdeck.deck.ui

import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.GpsState
import app.btgpsdeck.core.SignalState
import app.btgpsdeck.deck.DeckState
import app.btgpsdeck.deck.R
import app.btgpsdeck.deck.SinkResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OutlookTest {
    private val fix = Fix(41.0082, 28.9784, 40.5, 20.0f, 90f, 4.2f, 0)
    private val live = DeckState(SignalState.LIVE, GpsState.FIXED, fix, "Poco X7 Pro", SinkResult.OK)
    private val lost = live.copy(signal = SignalState.LOST, lastFix = null)
    private val searching = DeckState(phoneName = "Poco X7 Pro", sink = SinkResult.OK)

    @Test
    fun `clear sky only for a live position, and haze for a late one`() {
        assertEquals(Outlook(Weather.CLEAR, R.string.signal_live, fix = fix), outlook(live, silent = false))
        val late = live.copy(signal = SignalState.WARNING)
        assertEquals(
            Outlook(Weather.HAZE, R.string.signal_warning, warning = true, fix = fix), outlook(late, silent = false),
        )
    }

    @Test
    fun `whatever is wrong is named, with what to do, and hides the speed at once`() {
        // In each of them the last position may still be fresh for a few seconds.
        val faults = mapOf(
            live.copy(bluetoothOff = true) to R.string.bluetooth_off,
            live.copy(sink = SinkResult.NOT_ALLOWED) to R.string.mock_not_allowed,
            live.copy(sink = SinkResult.LOCATION_OFF) to R.string.location_off,
            live.copy(phoneGps = GpsState.DISABLED) to R.string.gps_disabled,
            live.copy(phoneGps = GpsState.NO_PERMISSION) to R.string.gps_no_permission,
            lost to R.string.signal_lost,
        )
        for ((state, title) in faults) {
            val outlook = outlook(state, silent = false)
            assertEquals(Outlook(Weather.FOG, title, outlook.hint, warning = true), outlook)
            assertNotNull(outlook.hint)
        }
    }

    @Test
    fun `the tablet's own fault comes before the phone's, and a cause before the loss`() {
        val everything = lost.copy(bluetoothOff = true, sink = SinkResult.NOT_ALLOWED, phoneGps = GpsState.DISABLED)
        assertEquals(R.string.bluetooth_off, outlook(everything, silent = true).title)
        assertEquals(R.string.mock_not_allowed, outlook(everything.copy(bluetoothOff = false), silent = true).title)
        assertEquals(R.string.gps_disabled, outlook(lost.copy(phoneGps = GpsState.DISABLED), silent = false).title)
    }

    @Test
    fun `nothing is wrong yet while the phone is looked for, waits for its position, or nobody drives`() {
        val calm = mapOf(
            searching to R.string.signal_no_link,
            searching.copy(signal = SignalState.WAITING) to R.string.signal_waiting,
            DeckState() to R.string.stopped,
        )
        for ((state, title) in calm) assertEquals(Outlook(Weather.FOG, title), outlook(state, silent = false))
        val silent = outlook(searching, silent = true)
        assertEquals(Outlook(Weather.FOG, R.string.phone_silent, R.string.phone_silent_hint, warning = true), silent)
    }

    @Test
    fun `position that a state should not have is not shown`() {
        assertNull(outlook(live.copy(signal = SignalState.LOST), silent = false).fix)
        assertNull(outlook(live.copy(signal = SignalState.WAITING), silent = false).fix)
        // Live without a position does not happen, but would be a clear sky without a speed.
        assertEquals(Weather.FOG, outlook(live.copy(lastFix = null), silent = false).weather)
    }

    @Test
    fun `positions that differ only in where the car is give the same state for the screens`() {
        val next = live.copy(lastFix = fix.copy(latitude = 41.01, longitude = 28.99, ageMs = 7, speedMps = 12f))
        assertEquals(live.withoutMovement(), next.withoutMovement())
        assertNull(lost.withoutMovement().lastFix)
        assertEquals("the outlook is the same too", outlook(live.withoutMovement(), false), outlook(next.withoutMovement(), false))
    }

    @Test
    fun `speed is read when it is shown, and a position without one shows dashes`() {
        var text = "50"
        val steady = outlook(live.withoutMovement(), silent = false).copy(fix = null, speed = { text })
        assertEquals(true, steady.hasPosition)
        assertEquals("50", steady.speedNow())
        text = "51"
        assertEquals("the same outlook, a new speed", "51", steady.speedNow())
        assertEquals("54", outlook(live.copy(lastFix = fix.copy(speedMps = 15f)), false).speedNow())
        assertEquals("--", outlook(live.copy(lastFix = fix.copy(speedMps = null)), false).speedNow())
        assertNull(outlook(lost, false).speedNow())
    }
}
