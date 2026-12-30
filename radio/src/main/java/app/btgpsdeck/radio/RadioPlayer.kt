@file:OptIn(UnstableApi::class)

package app.btgpsdeck.radio

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import app.btgpsdeck.core.OwnRadio.Trouble
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Directions take some seconds. Something that takes longer, like a call, is not worth the mobile data. */
private const val MUTE_LIMIT_MS = 30_000L

private val COMMANDS = Player.Commands.Builder().addAll(
    Player.COMMAND_PLAY_PAUSE, Player.COMMAND_PREPARE, Player.COMMAND_STOP, Player.COMMAND_RELEASE,
    Player.COMMAND_SET_MEDIA_ITEM, Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
    Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
    Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_TIMELINE, Player.COMMAND_GET_METADATA,
).build()

internal fun Station.toItem(): MediaItem = MediaItem.Builder().setMediaId(id).setMediaMetadata(
    MediaMetadata.Builder().setTitle(name).setIsPlayable(true).setIsBrowsable(false)
        .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION).build(),
).build()

/**
 * The favorites as a player, for a session: next and previous change the station. While it looks for a lost network it counts
 * as buffering, and never as an error, so that its service may go on.
 *
 * Only for the main thread.
 */
internal class RadioPlayer(
    private val context: Context,
    private val favorites: Favorites,
    private val scope: CoroutineScope,
    private val stream: Stream,
    internet: Internet,
    nowMs: () -> Long = SystemClock::elapsedRealtime,
) : SimpleBasePlayer(Looper.getMainLooper()) {
    private val tuner = Tuner(stream, internet, nowMs, context::log)
    private val focus = SoundFocus(context, ::mute, ::pauseNow)

    private var chosen: Station? = favorites.stations.value.find { it.id == favorites.last }
    private var isOn = false
    private var tuning: Job? = null
    private var muting: Job? = null
    private var reception = Reception()

    var onTrouble: (Trouble?) -> Unit = {}

    /** Somebody has started this station, and it is heard. */
    var onHeard: (Station) -> Unit = {}

    /** One that plays stays, also when it is removed from the favorites. */
    private val current: Station?
        get() = chosen?.takeIf { one -> isOn || favorites.stations.value.any { it.id == one.id } } ?: favorites.stations.value.firstOrNull()

    fun onFavorites() = invalidateState()

    private fun start(station: Station) {
        if (!focus.take()) return context.log("not started: Android gives the sound to somebody else")
        chosen = station
        favorites.last = station.id
        isOn = true
        muting?.cancel()
        muting = null
        stream.isMuted = false
        connect(station, isNew = true)
    }

    private fun connect(station: Station, isNew: Boolean) {
        val before = tuning
        var isCounted = !isNew
        receive(Reception())
        tuning = scope.launch {
            before?.cancelAndJoin()
            tuner.play(station) {
                receive(it)
                if (it.isHeard && !isCounted) {
                    isCounted = true
                    onHeard(station)
                }
            }
            pauseNow()
        }
    }

    private fun pauseNow() {
        if (!isOn) return
        isOn = false
        muting?.cancel()
        muting = null
        tuning?.cancel()
        focus.give()
        receive(Reception())
    }

    private fun receive(next: Reception) {
        val before = reception
        reception = next
        invalidateState()
        if (next.trouble != before.trouble) onTrouble(next.trouble)
    }

    private fun mute(isMuted: Boolean) {
        stream.isMuted = isMuted
        muting?.cancel()
        if (isMuted) {
            muting = scope.launch {
                delay(MUTE_LIMIT_MS)
                tuning?.cancel()
                tuning = null
                receive(Reception())
            }
        } else if (tuning == null) {
            chosen?.let { connect(it, isNew = false) }
        }
    }

    override fun getState(): State {
        val now = current
        val listed = favorites.stations.value
        val stations = if (now == null || listed.any { it.id == now.id }) listed else listed + now
        return State.Builder()
            .setAvailableCommands(COMMANDS)
            .setRepeatMode(REPEAT_MODE_ALL)
            .setPlayWhenReady(isOn, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(if (now == null) STATE_IDLE else if (isOn && !reception.isHeard) STATE_BUFFERING else STATE_READY)
            .setPlaylist(stations.map(::toData))
            .setCurrentMediaItemIndex(if (now == null) C.INDEX_UNSET else stations.indexOfFirst { it.id == now.id })
            .build()
    }

    private fun toData(station: Station) = MediaItemData.Builder(station.id).setMediaItem(station.toItem())
        .setIsDynamic(true).setLiveConfiguration(MediaItem.LiveConfiguration.UNSET).build()

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (!playWhenReady) pauseNow() else if (!isOn) current?.let(::start)
        return Futures.immediateVoidFuture()
    }

    /** A station from the list was chosen. It is turned on by the play that follows, unless the radio is on already. */
    override fun handleSetMediaItems(items: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        val station = favorites.stations.value.find { it.id == items.firstOrNull()?.mediaId }
        if (station != null) turnTo(station)
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val next = if (mediaItemIndex == C.INDEX_UNSET) null else getMediaItemAt(mediaItemIndex).mediaId
        val station = favorites.stations.value.find { it.id == next }
        if (station != null && station.id != current?.id) turnTo(station)
        return Futures.immediateVoidFuture()
    }

    private fun turnTo(station: Station) {
        if (isOn) {
            start(station)
        } else {
            chosen = station
            favorites.last = station.id
        }
    }

    override fun handlePrepare(): ListenableFuture<*> = Futures.immediateVoidFuture()

    override fun handleStop(): ListenableFuture<*> {
        pauseNow()
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> = handleStop()
}
