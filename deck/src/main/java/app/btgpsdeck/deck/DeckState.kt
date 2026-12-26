package app.btgpsdeck.deck

import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.GpsState
import app.btgpsdeck.core.SignalState

/** Everything the screen needs to know about the bridge. */
data class DeckState(
    /** Never LIVE or WARNING while the map does not get the positions: see [sink]. */
    val signal: SignalState = SignalState.NO_LINK,
    /** What the phone's GPS is doing. Null: not connected, or the phone has not said it yet. */
    val phoneGps: GpsState? = null,
    /** Null unless [signal] is LIVE or WARNING, so that nobody can show an old position by mistake. */
    val lastFix: Fix? = null,
    /** Null: the bridge is not running, so nobody is looking for a phone. */
    val phoneName: String? = null,
    /** Whether the map can get positions from us. Null: not tried yet. */
    val sink: SinkResult? = null,
    /** This tablet's own Bluetooth is off, so nobody can look for the phone, whatever [signal] says. */
    val bluetoothOff: Boolean = false,
)
