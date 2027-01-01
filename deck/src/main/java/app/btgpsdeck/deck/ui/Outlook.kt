package app.btgpsdeck.deck.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.GpsState
import app.btgpsdeck.core.SignalState
import app.btgpsdeck.deck.DeckState
import app.btgpsdeck.deck.R
import app.btgpsdeck.deck.SinkResult
import kotlinx.coroutines.delay

/** The call that wakes the phone fails and the next one connects, so a healthy phone needs well under a minute. */
private const val HINT_AFTER_MS = 60_000L

/** How much of the landscape is visible: all of it only while the position can be trusted. */
internal enum class Weather { CLEAR, HAZE, FOG }

/** How things stand, in the words and the weather that the driver sees. */
internal data class Outlook(
    val weather: Weather,
    val title: Int,
    /** What the driver can do about it. Null: nothing, or nothing yet. */
    val hint: Int? = null,
    /** Something is wrong, so the title is on a yellow plate. */
    val warning: Boolean = false,
    /** Null in the fog, so that nobody can show an old position by mistake. */
    val fix: Fix? = null,
    /**
     * Instead of [fix], for the screens: the speed that is read only where it is shown, so that no screen is composed
     * again because a position came. The same function, as long as the position is the same kind of answer.
     */
    val speed: (() -> String)? = null,
) {
    /** Whether there is a position that may be shown. */
    val hasPosition: Boolean get() = fix != null || speed != null

    /** Null: no position. Read it in the smallest part of the screen that shows it. */
    fun speedNow(): String? = speed?.invoke() ?: fix?.let(::speedText)
}

/** Stands for any position in the state that the screens see: the position itself comes by [Outlook.speed]. */
private val SOME_POSITION = Fix(0.0, 0.0, null, null, null, 0f, 0)

/** The state without the changing parts of the position, so that it is equal from one position to the next. */
internal fun DeckState.withoutMovement(): DeckState = if (lastFix == null) this else copy(lastFix = SOME_POSITION)

/** One thing at a time: the tablet's own faults first, then the phone's. [silent]: the phone was given its time. */
internal fun outlook(state: DeckState, silent: Boolean): Outlook {
    fun calm(title: Int) = Outlook(Weather.FOG, title)
    fun fault(title: Int, hint: Int) = Outlook(Weather.FOG, title, hint, warning = true)
    return when {
        state.phoneName == null -> calm(R.string.stopped)
        state.bluetoothOff -> fault(R.string.bluetooth_off, R.string.bluetooth_off_hint)
        state.sink == SinkResult.NOT_ALLOWED -> fault(R.string.mock_not_allowed, R.string.mock_not_allowed_hint)
        state.sink == SinkResult.LOCATION_OFF -> fault(R.string.location_off, R.string.location_off_hint)
        state.phoneGps == GpsState.DISABLED -> fault(R.string.gps_disabled, R.string.gps_disabled_hint)
        state.phoneGps == GpsState.NO_PERMISSION -> fault(R.string.gps_no_permission, R.string.gps_no_permission_hint)
        state.signal == SignalState.NO_LINK ->
            if (silent) fault(R.string.phone_silent, R.string.phone_silent_hint) else calm(R.string.signal_no_link)
        state.signal == SignalState.WAITING -> calm(R.string.signal_waiting)
        state.signal == SignalState.LOST || state.lastFix == null ->
            fault(R.string.signal_lost, R.string.signal_lost_hint)
        state.signal == SignalState.WARNING ->
            Outlook(Weather.HAZE, R.string.signal_warning, warning = true, fix = state.lastFix)
        else -> Outlook(Weather.CLEAR, R.string.signal_live, fix = state.lastFix)
    }
}

/** [state] comes from [withoutMovement]. Whenever there is a position, [speed] tells its speed. */
@Composable
internal fun rememberOutlook(state: DeckState, speed: () -> String): Outlook {
    val searching = state.phoneName != null && state.signal == SignalState.NO_LINK && !state.bluetoothOff
    val silent by produceState(false, searching) {
        value = false
        if (searching) {
            delay(HINT_AFTER_MS)
            value = true
        }
    }
    val outlook = outlook(state, silent)
    return if (outlook.fix == null) outlook else outlook.copy(fix = null, speed = speed)
}
