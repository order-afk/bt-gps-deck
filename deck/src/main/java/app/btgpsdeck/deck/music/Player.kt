package app.btgpsdeck.deck.music

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioPlaybackConfiguration
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import app.btgpsdeck.core.OwnRadio
import app.btgpsdeck.core.cover.CoverSeed
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * An app that plays, as far as it tells. Keeps the last answers, as each question to it would copy its cover again. Android
 * only tells about the ones that it lists, so [onClosed] is for the one that was started here.
 */
internal class Player(
    context: Context, val controller: MediaController, private val onChange: () -> Unit,
    /** Where the cover is copied, scaled and looked at. It is no work for the main thread. */
    private val artDispatcher: CoroutineDispatcher = Dispatchers.Default,
    onClosed: () -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Only the newest song's cover counts: a cover that is still being read is dropped when the next song comes. */
    private var artJob: Job? = null
    private var playback: PlaybackState? = controller.playbackState

    /** The words come at once, the cover a moment later. */
    var song: Song? = null
        private set

    /** The app's own name for what it plays, if it gives one. A station has the same one in the app's list. */
    var mediaId: String? = controller.metadata?.mediaId()
        private set

    /** Only from the own radio: what others put there is none of our business. */
    var trouble: OwnRadio.Trouble? = troubleIn(controller.extras)
        private set

    val name: String? = context.nameOfApp(controller.packageName)

    val isPlaying: Boolean
        get() = playback?.state in PLAYING

    /** Null: it says nothing about it, as an app for a tuner in hardware may do. */
    val isPlayingOrUnknown: Boolean?
        get() = isPlaying.takeUnless { playback == null || playback?.state == PlaybackState.STATE_NONE }

    val progress: Progress?
        get() = playback?.takeIf { it.position >= 0 && it.lastPositionUpdateTime > 0 }?.let {
            Progress(it.position, if (isPlaying) it.playbackSpeed else 0f, it.lastPositionUpdateTime)
        }

    val canSeek: Boolean
        get() = (playback?.actions ?: 0) and PlaybackState.ACTION_SEEK_TO != 0L

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            playback = state
            onChange()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            showSong(metadata)
            mediaId = metadata?.mediaId()
            onChange()
        }

        override fun onExtrasChanged(extras: Bundle?) {
            trouble = troubleIn(extras)
            onChange()
        }

        override fun onSessionDestroyed() = onClosed()
    }

    init {
        showSong(controller.metadata)
        controller.registerCallback(callback, Handler(Looper.getMainLooper()))
    }

    fun close() {
        controller.unregisterCallback(callback)
        scope.cancel()
    }

    private fun showSong(metadata: MediaMetadata?) {
        artJob?.cancel()
        artJob = null
        val shown = metadata?.toSong()
        song = shown
        val cover = metadata?.coverBitmap()
        if (shown == null || cover == null) return
        artJob = scope.launch {
            val art = withContext(artDispatcher) { cover.toArt() } ?: return@launch
            song = shown.copy(cover = art.first, seed = art.second)
            onChange()
        }
    }

    private fun troubleIn(extras: Bundle?): OwnRadio.Trouble? {
        if (controller.packageName != OwnRadio.PACKAGE) return null
        val name = extras?.getString(OwnRadio.TROUBLE)
        return OwnRadio.Trouble.entries.find { it.name == name }
    }
}

/** The sessions of all apps, which Android only shows with [MusicAccess]. */
internal class ActiveSessions(private val context: Context, onChange: (List<MediaController>) -> Unit) {
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val listener = MediaSessionManager.OnActiveSessionsChangedListener { onChange(it.orEmpty()) }

    /** Those of now, and from then on every change. Null: no access. */
    fun start(): List<MediaController>? {
        if (!MusicAccess.isGranted(context)) return null
        return try {
            val access = MusicAccess.component(context)
            sessions.addOnActiveSessionsChangedListener(listener, access, Handler(Looper.getMainLooper()))
            sessions.getActiveSessions(access)
        } catch (_: SecurityException) {
            null // It was taken away between the question and this.
        }
    }

    fun stop() = sessions.removeOnActiveSessionsChangedListener(listener)
}

/** Music, and nothing that is spoken: directions have a usage of their own. */
internal fun List<AudioPlaybackConfiguration>.isMusicHeard() = any { it.audioAttributes.usage == AudioAttributes.USAGE_MEDIA }

private fun MediaMetadata.mediaId(): String? = getString(MediaMetadata.METADATA_KEY_MEDIA_ID)?.ifEmpty { null }

private val PLAYING = setOf(
    PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_FAST_FORWARDING,
    PlaybackState.STATE_REWINDING, PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
)

/** Without the cover: that is a lot of pixels, and comes later. */
private fun MediaMetadata.toSong(): Song? {
    // The description knows which of the many titles a player means. On Android 15+, reading it copies the cover bitmap
    // and throws if the player already recycled it.
    val desc = try { description } catch (_: IllegalStateException) { null }
    val title = (desc?.title ?: getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: getString(MediaMetadata.METADATA_KEY_TITLE))
        ?.toString()?.trim().orEmpty().ifEmpty { return null }
    val artist = getString(MediaMetadata.METADATA_KEY_ARTIST)
        ?: desc?.subtitle?.toString()
        ?: getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
    return Song(
        title, artist?.trim()?.ifEmpty { null }, null, null,
        getLong(MediaMetadata.METADATA_KEY_DURATION).takeIf { it > 0 },
    )
}

private fun MediaMetadata.coverBitmap(): Bitmap? =
    (getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: getBitmap(MediaMetadata.METADATA_KEY_ART) ?: try { description.iconBitmap } catch (_: IllegalStateException) { null })
        ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }

private fun Bitmap.toArt(): Pair<ImageBitmap, CoverSeed>? {
    if (isRecycled) return null
    val seed = seed() ?: return null
    return asImageBitmap() to seed
}

private fun Bitmap.seed(): CoverSeed? {
    val readable = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) ?: return null else this
    val size = CoverSeed.SAMPLE_SIZE
    val pixels = IntArray(size * size)
    var scaled: Bitmap? = null
    try {
        scaled = readable.scale(size, size)
        scaled.getPixels(pixels, 0, size, 0, 0, size, size)
    } finally {
        if (scaled != null && scaled !== readable) scaled.recycle()
        if (readable !== this) readable.recycle()
    }
    return CoverSeed.of(pixels)
}
