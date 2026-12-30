package app.btgpsdeck.radio

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val HTTP_TIMEOUT_MS = 8000

/** A server that sends less than it plays never runs into the timeout above. */
private const val SILENCE_LIMIT_MS = 20_000L

/**
 * Every connection has a player of its own. So a pause leaves no buffer behind, and no connection. The player holds a wake lock
 * for as long as it exists, and never for a pause between two tries.
 */
@OptIn(UnstableApi::class)
internal class ExoStream(
    private val context: Context,
    private val renderers: RenderersFactory = DefaultRenderersFactory(context),
) : Stream {
    private var player: ExoPlayer? = null

    override var isMuted = false
        set(value) {
            field = value
            player?.volume = if (value) 0f else 1f
        }

    private fun build(): ExoPlayer {
        // Many stations send from http to https or back.
        val http = DefaultHttpDataSource.Factory().setUserAgent(USER_AGENT).setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(HTTP_TIMEOUT_MS).setReadTimeoutMs(HTTP_TIMEOUT_MS)
        // The tuner tries again, as only it knows about the network. What was loaded is still played to its end.
        val sources = DefaultMediaSourceFactory(http).setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(0))
        val music = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
        return ExoPlayer.Builder(context, renderers, sources).setAudioAttributes(music, false)
            .setWakeMode(C.WAKE_MODE_NETWORK).build()
    }

    override suspend fun play(station: Station, onSound: (Boolean) -> Unit): Failure = coroutineScope {
        val end = CompletableDeferred<Failure>()
        val player = build()
        var silence: Job? = null
        fun watch(isHeard: Boolean) {
            silence?.cancel()
            silence = if (isHeard) null else launch {
                delay(SILENCE_LIMIT_MS)
                end.complete(Failure.SILENT)
            }
        }
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (end.isCompleted) return
                watch(isPlaying)
                onSound(isPlaying)
            }

            override fun onPlaybackStateChanged(state: Int) {
                // A live stream has no end. A connection that was cut can look like one.
                if (state == Player.STATE_ENDED) end.complete(Failure.SILENT)
            }

            override fun onPlayerError(error: PlaybackException) {
                end.complete(failureOf(error))
            }
        })
        this@ExoStream.player = player
        try {
            player.volume = if (isMuted) 0f else 1f
            player.setMediaItem(
                MediaItem.Builder().setUri(station.url).setMimeType(if (station.hls) MimeTypes.APPLICATION_M3U8 else null).build(),
            )
            player.prepare()
            player.play()
            watch(false)
            end.await()
        } finally {
            silence?.cancel()
            if (this@ExoStream.player === player) this@ExoStream.player = null
            player.release()
        }
    }

    private fun failureOf(error: Throwable): Failure {
        val causes = generateSequence(error) { it.cause }
        val isSilent = causes.any { it is HttpDataSource.HttpDataSourceException && it !is HttpDataSource.InvalidResponseCodeException }
        return if (isSilent) Failure.SILENT else Failure.REFUSED
    }
}
