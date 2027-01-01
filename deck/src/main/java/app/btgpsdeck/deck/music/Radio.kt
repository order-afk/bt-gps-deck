package app.btgpsdeck.deck.music

import androidx.compose.runtime.Immutable
import app.btgpsdeck.core.OwnRadio.Trouble

/** How far the chosen radio app lets others in. */
internal enum class Reach {
    /** It tells its stations, and takes keys too. */
    STATIONS,

    /** Only play, pause, next and previous. */
    KEYS,

    /** Nothing but to open it. */
    OPEN,
}

@Immutable
internal data class Radio(
    /** The name of the app. */
    val name: String,
    val reach: Reach,
    /** Null: it cannot be known. A tuner in hardware is not among the sounds that Android tells about. */
    val playing: Boolean? = null,
    /** Play was tapped, and the app has not answered yet. */
    val starting: Boolean = false,
    /** The app was asked for its stations and has not answered yet. */
    val asking: Boolean = false,
    /** What the app says about what it plays. */
    val title: String? = null,
    val stations: List<Station> = emptyList(),
    /** The one that plays, by its id. While another one starts, that one. */
    val station: String? = null,
    /** The app was asked for this one and did not play it. */
    val refused: Station? = null,
    /** Android lets this app see what plays. Without it some apps do not start a station for it. */
    val hasAccess: Boolean = false,
    /** It belongs to this deck, and needs no access. */
    val isOwn: Boolean = false,
    /** It is on, but nothing is heard, and it goes on trying. Only the own one tells. */
    val trouble: Trouble? = null,
)
