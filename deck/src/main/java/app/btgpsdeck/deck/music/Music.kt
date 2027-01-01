package app.btgpsdeck.deck.music

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import app.btgpsdeck.core.cover.CoverSeed

/** What a player tells about what it plays. [seed] belongs to [cover]. */
@Immutable
internal data class Song(
    val title: String, val artist: String?, val cover: ImageBitmap?, val seed: CoverSeed?, val durationMs: Long?,
)

/** Where the song was at [atMs] of the clock that counts since the tablet started. */
internal data class Progress(val positionMs: Long, val speed: Float, val atMs: Long) {
    fun at(nowMs: Long): Long = positionMs + ((nowMs - atMs) * speed).toLong()
}

@Immutable
internal data class Music(
    val playing: Boolean = false,
    /** Play was tapped, and the player has not answered yet. */
    val starting: Boolean = false,
    /** Android lets this app see what plays. Without it, the rest below stays null. */
    val hasAccess: Boolean = false,
    /** The name of the app that plays. */
    val player: String? = null,
    val song: Song? = null,
    val progress: Progress? = null,
    /** The player lets others move to another place in the song. */
    val canSeek: Boolean = false,
)
