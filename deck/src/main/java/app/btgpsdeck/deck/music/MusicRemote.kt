package app.btgpsdeck.deck.music

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import app.btgpsdeck.core.cover.CoverSeed
import app.btgpsdeck.deck.log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

private const val ANSWER_WITHIN_MS = 4000L

/** A player that has to be started first needs more time on this tablet. */
private const val WAKE_WITHIN_MS = 8000L

/** Only to see in the log whether it worked. */
private const val PAUSE_WITHIN_MS = 2000L

/**
 * Commands whatever plays on the tablet, and plays nothing itself. Its commands are the keys of a headset. With
 * [MusicAccess] it knows the players and what they play. Without it, Android sends the keys to the one that was heard last.
 * The user can also choose one app. Then all others are left alone, and that one is started when it does not run.
 *
 * Only for the main thread. It listens between [start] and [stop], which is while the deck can be seen.
 */
internal class MusicRemote(
    private val context: Context,
    private val waker: PlayerWaker = AndroidPlayerWaker(context),
    private val seek: (MediaController, Long) -> Unit = { player, positionMs -> player.transportControls.seekTo(positionMs) },
    private val send: (MediaController, KeyEvent) -> Unit = { player, key -> player.dispatchMediaButtonEvent(key) },
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val mutableMusic = MutableStateFlow(Music())
    val music: StateFlow<Music> = mutableMusic.asStateFlow()

    private val choice = PlayerChoice(context)

    /** The package of the only app to command. Null: whatever was heard last. */
    var chosen: String? = null
        private set
    private var active = emptyList<MediaController>()

    /** The chosen player, if this app had to start it. */
    private var woken: MediaController? = null
    private var players = emptyList<Player>()
    private var isHeard = false

    private val onPlayback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) = hear(configs)
    }
    private val onSessions = MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }

    fun start() {
        chosen = choice.load()
        audio.registerAudioPlaybackCallback(onPlayback, main)
        val hasAccess = MusicAccess.isGranted(context)
        val found = if (hasAccess) sessionsOrNull() else null
        mutableMusic.update { it.copy(hasAccess = found != null) }
        hear(audio.activePlaybackConfigurations)
        follow(found.orEmpty())
    }

    fun stop() {
        audio.unregisterAudioPlaybackCallback(onPlayback)
        sessions.removeOnActiveSessionsChangedListener(onSessions)
        letGo()
        follow(emptyList())
    }

    /** Null: whatever was heard last. */
    fun choose(packageName: String?) {
        choice.save(packageName)
        chosen = packageName
        letGo()
        follow(active)
    }

    private fun letGo() {
        waker.release()
        woken = null
    }

    /** Null: the access was taken away between the question and this. */
    private fun sessionsOrNull(): List<MediaController>? = try {
        val access = MusicAccess.component(context)
        sessions.addOnActiveSessionsChangedListener(onSessions, access, main)
        sessions.getActiveSessions(access)
    } catch (_: SecurityException) {
        null
    }

    /** Spoken directions have a usage of their own, and are not music. */
    private fun hear(configs: List<AudioPlaybackConfiguration>) {
        isHeard = configs.any { it.audioAttributes.usage == AudioAttributes.USAGE_MEDIA }
        publish()
    }

    private fun follow(controllers: List<MediaController>) {
        active = controllers
        val wanted = controllers.filter { chosen == null || it.packageName == chosen } + listOfNotNull(woken)
        val known = players.associateBy { it.controller.sessionToken }
        val next = wanted.distinctBy { it.sessionToken }.map { known[it.sessionToken] ?: Player(it) }
        for (player in players - next.toSet()) player.close()
        players = next
        publish()
    }

    /** The one that plays, or else the one that Android calls the most important. */
    private fun current(): Player? = players.firstOrNull { it.isPlaying } ?: players.firstOrNull()

    private fun publish() {
        val player = current()
        mutableMusic.update {
            it.copy(
                // With access, music from an app that was not chosen is none of its business.
                playing = player?.isPlaying ?: (isHeard && (chosen == null || !it.hasAccess)),
                player = player?.name ?: chosen?.let(context::nameOfApp),
                song = player?.song,
                progress = player?.progress,
                canSeek = it.hasAccess && player?.canSeek == true,
            )
        }
    }

    /** Pause or play. False: nothing plays, and no player has answered. */
    suspend fun toggle(): Boolean {
        if (music.value.playing) {
            press(KeyEvent.KEYCODE_MEDIA_PAUSE)
            report("pause", withTimeoutOrNull(PAUSE_WITHIN_MS) { music.first { !it.playing } } != null)
            return true
        }
        // A second tap would ask a player that is just starting once more.
        if (music.value.starting) return true
        mutableMusic.update { it.copy(starting = true) }
        try {
            val asleep = chosen?.takeIf { current() == null }
            val answered = withTimeoutOrNull(if (asleep == null) ANSWER_WITHIN_MS else WAKE_WITHIN_MS) {
                if (asleep == null) press(KeyEvent.KEYCODE_MEDIA_PLAY) else wake(asleep)
                music.first { it.playing }
            }
            report("play", answered != null)
            return answered != null
        } finally {
            mutableMusic.update { it.copy(starting = false) }
        }
    }

    private suspend fun wake(packageName: String) {
        val token = waker.connect(packageName)
        if (token != null) {
            woken = MediaController(context, token)
            follow(active)
            press(KeyEvent.KEYCODE_MEDIA_PLAY)
        } else {
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                waker.knock(packageName, KeyEvent(action, KeyEvent.KEYCODE_MEDIA_PLAY))
            }
        }
    }

    /** Which player, and whether it did it. Never what it plays. */
    private fun report(command: String, worked: Boolean) {
        val target = current()?.controller?.packageName ?: chosen ?: "the last one heard"
        context.log("music: $command to $target ${if (worked) "worked" else "had no effect"}, access: ${music.value.hasAccess}")
    }

    fun next() = press(KeyEvent.KEYCODE_MEDIA_NEXT)

    fun previous() = press(KeyEvent.KEYCODE_MEDIA_PREVIOUS)

    /** There is no key for this. Players take it from an app with notification access, so only then it is offered. */
    fun seekTo(positionMs: Long) {
        if (music.value.canSeek) current()?.let { seek(it.controller, positionMs) }
    }

    /**
     * Always as a key, and never with `transportControls` or the one key for play and pause. Players that are built with
     * Media3 silently drop those two from an app without notification access, and remember that for minutes after it got
     * it. They take these keys from everybody, as a headset has no permissions either.
     */
    private fun press(code: Int) {
        val player = current()?.controller
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val key = KeyEvent(action, code)
            if (player != null) {
                send(player, key)
            } else if (chosen == null || !music.value.hasAccess) {
                audio.dispatchMediaKeyEvent(key)
            }
        }
    }

    /** Keeps the last answers, as each question to a player would copy its cover again. */
    private inner class Player(val controller: MediaController) {
        private var playback: PlaybackState? = controller.playbackState
        var song: Song? = controller.metadata?.toSong()
            private set

        val name: String? = context.nameOfApp(controller.packageName)

        val isPlaying: Boolean
            get() = playback?.state in PLAYING

        val progress: Progress?
            get() = playback?.takeIf { it.position >= 0 && it.lastPositionUpdateTime > 0 }?.let {
                Progress(it.position, if (isPlaying) it.playbackSpeed else 0f, it.lastPositionUpdateTime)
            }

        val canSeek: Boolean
            get() = (playback?.actions ?: 0) and PlaybackState.ACTION_SEEK_TO != 0L

        private val callback = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                playback = state
                publish()
            }

            override fun onMetadataChanged(metadata: MediaMetadata?) {
                song = metadata?.toSong()
                publish()
            }

            /** Android only tells about the ones that it lists, and not about the one that was started here. */
            override fun onSessionDestroyed() {
                if (controller != woken) return
                letGo()
                follow(active)
            }
        }

        init {
            controller.registerCallback(callback, main)
        }

        fun close() = controller.unregisterCallback(callback)
    }
}

private val PLAYING = setOf(
    PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_FAST_FORWARDING,
    PlaybackState.STATE_REWINDING, PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
)

private fun MediaMetadata.toSong(): Song? {
    // The description knows which of the many titles a player means.
    val title = description.title?.toString()?.trim().orEmpty().ifEmpty { return null }
    val artist = getString(MediaMetadata.METADATA_KEY_ARTIST) ?: description.subtitle?.toString()
    val cover = (getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: getBitmap(MediaMetadata.METADATA_KEY_ART) ?: description.iconBitmap)
        ?.takeIf { it.width > 0 && it.height > 0 }
    return Song(
        title,
        artist?.trim()?.ifEmpty { null },
        cover?.asImageBitmap(),
        cover?.seed(),
        getLong(MediaMetadata.METADATA_KEY_DURATION).takeIf { it > 0 },
    )
}

private fun Bitmap.seed(): CoverSeed {
    val readable = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this
    val size = CoverSeed.SAMPLE_SIZE
    val pixels = IntArray(size * size)
    readable.scale(size, size).getPixels(pixels, 0, size, 0, 0, size, size)
    return CoverSeed.of(pixels)
}
