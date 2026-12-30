package app.btgpsdeck.radio

import app.btgpsdeck.core.OwnRadio.Trouble
import app.btgpsdeck.core.ReconnectPolicy
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withTimeoutOrNull

/** A connection that lasted this long was a good one, so the next pause is a short one again. */
private const val STEADY_MS = 10_000L

/** Nobody listens to an hour of silence. A radio that was forgotten must not go on trying for ever. */
internal const val GIVE_UP_MS = 60 * 60_000L

/** Why a stream has ended. */
internal enum class Failure {
    /** The server is there, but has nothing that can be played. */
    REFUSED,

    /** Nobody answers, or not any more. */
    SILENT,
}

internal interface Stream {
    var isMuted: Boolean

    /** Connects anew and plays from now on, until it fails or is cancelled. [onSound] tells whether it can be heard. */
    suspend fun play(station: Station, onSound: (Boolean) -> Unit): Failure
}

internal data class Reception(val isHeard: Boolean = false, val trouble: Trouble? = null)

/** Keeps a station on, through tunnels and dead servers. */
internal class Tuner(
    private val stream: Stream,
    private val internet: Internet,
    private val nowMs: () -> Long,
    private val log: (String) -> Unit,
) {
    /** Until it is cancelled, or nothing was heard for [GIVE_UP_MS]. */
    suspend fun play(station: Station, tell: (Reception) -> Unit) = coroutineScope {
        keepOn(station, internet.networks().stateIn(this), tell)
        coroutineContext.cancelChildren()
    }

    private suspend fun keepOn(station: Station, network: StateFlow<Long?>, tell: (Reception) -> Unit) {
        var trouble: Trouble? = null
        var attempt = 0
        var heardAtMs = nowMs()

        fun fail(why: Trouble) {
            if (why != trouble) log("nothing is heard: $why")
            trouble = why
            tell(Reception(trouble = why))
        }

        while (true) {
            val leftMs = heardAtMs + GIVE_UP_MS - nowMs()
            if (leftMs <= 0) return log("given up")
            val used = network.value
            if (used == null) {
                fail(Trouble.NO_NETWORK)
                withTimeoutOrNull(leftMs) { network.first { it != null } }
                attempt = 0
                continue
            }
            var beganMs: Long? = null
            var isHeard = false
            val failure = stream.play(station) {
                if (isHeard) heardAtMs = nowMs()
                isHeard = it
                if (it) {
                    if (trouble != null) log("heard again")
                    trouble = null
                    beganMs = beganMs ?: nowMs()
                    heardAtMs = nowMs()
                }
                tell(Reception(it, trouble))
            }
            if (isHeard) heardAtMs = nowMs()
            if (beganMs?.let { nowMs() - it >= STEADY_MS } == true) attempt = 0
            val isOffline = network.value == null || failure == Failure.SILENT && !internet.answersWithout(station)
            fail(if (isOffline) Trouble.NO_NETWORK else Trouble.STATION)
            // A new network is worth a try at once.
            val isNew = withTimeoutOrNull(ReconnectPolicy.delayMs(attempt++)) { network.first { it != null && it != used } } != null
            if (isNew) attempt = 0
        }
    }
}
