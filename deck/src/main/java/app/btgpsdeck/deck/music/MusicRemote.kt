package app.btgpsdeck.deck.music

import android.content.Context
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.session.MediaController
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import app.btgpsdeck.deck.log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

internal const val ANSWER_WITHIN_MS = 4000L

/** A player that has to be started first needs more time on this tablet. */
internal const val WAKE_WITHIN_MS = 8000L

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
    private val artDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val send: (MediaController, KeyEvent) -> Unit = { player, key -> player.dispatchMediaButtonEvent(key) },
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val sessions = ActiveSessions(context, ::follow)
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

    /** The chosen radio app. Its sound is no music, unless the same app is chosen for both. */
    var radio: String? = null
        set(value) {
            if (field == value) return
            field = value
            follow(active)
        }

    /** The radio was started last, so what is heard from an unknown app is the radio. */
    var isRadioHeard = false
        set(value) {
            if (field == value) return
            field = value
            publish()
        }

    /** A player that tells about itself has begun to play. */
    var onStarted: () -> Unit = {}

    /** Not only something that is heard. */
    val isKnownToPlay: Boolean
        get() = current()?.isPlaying == true

    /** What is heard counts as music even if no player tells about it. */
    val takesUnknown: Boolean
        get() = chosen == null || !music.value.hasAccess

    private val onPlayback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) = hear(configs)
    }

    fun start() {
        chosen = choice.load()
        audio.registerAudioPlaybackCallback(onPlayback, main)
        val found = sessions.start()
        mutableMusic.update { it.copy(hasAccess = found != null) }
        hear(audio.activePlaybackConfigurations)
        follow(found.orEmpty())
    }

    fun stop() {
        audio.unregisterAudioPlaybackCallback(onPlayback)
        sessions.stop()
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

    private fun hear(configs: List<AudioPlaybackConfiguration>) {
        isHeard = configs.isMusicHeard()
        publish()
    }

    private fun follow(controllers: List<MediaController>) {
        active = controllers
        val wanted = controllers.filter { it.packageName == chosen || chosen == null && it.packageName != radio } + listOfNotNull(woken)
        val known = players.associateBy { it.controller.sessionToken }
        val next = wanted.distinctBy { it.sessionToken }.map { known[it.sessionToken] ?: open(it) }
        for (player in players - next.toSet()) player.close()
        players = next
        publish()
    }

    /** Android only tells about the end of the sessions that it lists, and not about the one that was started here. */
    private fun open(controller: MediaController) = Player(context, controller, ::publish, artDispatcher = artDispatcher, onClosed = {
        if (controller == woken) {
            letGo()
            follow(active)
        }
    })

    /** The one that plays, or else the one that Android calls the most important. */
    private fun current(): Player? = players.firstOrNull { it.isPlaying } ?: players.firstOrNull()

    private var wasKnownToPlay = false

    private fun publish() {
        val player = current()
        mutableMusic.update {
            it.copy(
                // With access, music from an app that was not chosen is none of its business.
                playing = player?.isPlaying ?: (isHeard && !isRadioHeard && (chosen == null || !it.hasAccess)),
                player = player?.name ?: chosen?.let(context::nameOfApp),
                song = player?.song,
                progress = player?.progress,
                canSeek = it.hasAccess && player?.canSeek == true,
            )
        }
        val starts = isKnownToPlay && !wasKnownToPlay
        wasKnownToPlay = isKnownToPlay
        if (starts) onStarted()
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
        // The key would start the radio, and there is no other way to a player that nobody knows.
        if (isRadioLastHeard()) return false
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

    /** Without a player of its own, a key goes to the app that was heard last, whichever that is. */
    private fun isRadioLastHeard() = isRadioHeard && chosen == null && current() == null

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
        if (code != KeyEvent.KEYCODE_MEDIA_PAUSE && isRadioLastHeard()) return
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val key = KeyEvent(action, code)
            if (player != null) {
                send(player, key)
            } else if (chosen == null || !music.value.hasAccess) {
                audio.dispatchMediaKeyEvent(key)
            }
        }
    }
}
