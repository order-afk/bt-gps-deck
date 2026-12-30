package app.btgpsdeck.deck.music

import android.content.Context
import android.media.AudioManager
import android.media.session.MediaController
import android.os.SystemClock
import android.view.KeyEvent
import app.btgpsdeck.core.OwnRadio
import app.btgpsdeck.deck.log
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The deck and the buttons over the map each have a remote, and never at the same time. The last command to an app that says
 * nothing about itself has to survive the change between them.
 */
private var wasAskedToPlay = false

/**
 * Commands the one app that was chosen for the radio, with the keys of a headset like [MusicRemote]. Only a station has no
 * key: that goes through `transportControls`, which an app may drop without a word.
 *
 * Only for the main thread. It listens between [start] and [stop], which is while the deck can be seen.
 */
internal class RadioRemote(
    private val context: Context,
    private val waker: PlayerWaker = AndroidPlayerWaker(context),
    private val tune: (MediaController, String) -> Unit = { player, id -> player.transportControls.playFromMediaId(id, null) },
    private val controllerOf: (android.media.session.MediaSession.Token) -> MediaController = { MediaController(context, it) },
    private val send: (MediaController, KeyEvent) -> Unit = { player, key -> player.dispatchMediaButtonEvent(key) },
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val sessions = ActiveSessions(context, ::follow)
    private val choice = PlayerChoice(context, PlayerChoice.RADIO)
    private val mutableRadio = MutableStateFlow<Radio?>(null)

    /** Null: no app was chosen for the radio, or it was removed. */
    val radio: StateFlow<Radio?> = mutableRadio.asStateFlow()

    var chosen: String? = null
        private set
    private var hasAccess = false
    private var offer = Offer(session = false, keys = false)
    private var active = emptyList<MediaController>()
    private var players = emptyList<Player>()

    /** The session of the app after connecting to it. That needs no access. */
    private var linked: MediaController? = null
    private val linking = Mutex()
    private var isShut = false

    private var stations = emptyList<Station>()
    private var isBrowsing = false
    private var isAsking = false
    private var isStarting = false
    private var wanted: Station? = null
    private var refused: Station? = null
    private var askedAtMs: Long? = null

    /** Goes up with everything that the app tells, also what [Radio] has no room for. */
    private val news = MutableStateFlow(0)

    /** The app tells that it has begun to play. */
    var onStarted: () -> Unit = {}

    /** What is heard from now on is probably the radio, even if it says nothing about itself. */
    val isExpected: Boolean
        get() = isStarting || wanted != null || askedAtMs?.let { SystemClock.elapsedRealtime() - it < WAKE_WITHIN_MS } == true

    fun start() {
        chosen = choice.load()
        lookUp()
        val found = if (chosen != null) sessions.start() else null
        hasAccess = found != null
        follow(found.orEmpty())
    }

    fun stop() {
        sessions.stop()
        letGo()
        follow(emptyList())
    }

    /** Null: no radio. */
    fun choose(packageName: String?) {
        stop()
        choice.save(packageName)
        stations = emptyList()
        refused = null
        wasAskedToPlay = false
        askedAtMs = null
        start()
    }

    private fun lookUp() {
        offer = chosen?.let(waker::offerOf) ?: Offer(session = false, keys = false)
        isShut = false
    }

    /** False: the app was removed while the deck was open. Another one may have taken its place. */
    private fun isStillThere(): Boolean {
        if (chosen != null && choice.load() != chosen) {
            stop()
            stations = emptyList()
            start()
        }
        return chosen != null
    }

    private fun letGo() {
        waker.release()
        linked = null
    }

    private fun follow(controllers: List<MediaController>) {
        active = controllers
        val mine = listOfNotNull(linked) + controllers.filter { it.packageName == chosen }
        val known = players.associateBy { it.controller.sessionToken }
        val next = mine.distinctBy { it.sessionToken }.map { known[it.sessionToken] ?: open(it) }
        for (player in players - next.toSet()) player.close()
        players = next
        publish()
    }

    private fun open(controller: MediaController) = Player(context, controller, ::publish) {
        if (controller == linked) {
            letGo()
            follow(active)
        }
    }

    private fun current(): Player? = players.firstOrNull { it.isPlaying } ?: players.firstOrNull()

    private fun publish() {
        val before = mutableRadio.value?.playing
        val player = current()
        mutableRadio.value = chosen?.let(context::nameOfApp)?.let { name ->
            Radio(
                name = name,
                reach = when {
                    stations.isNotEmpty() -> Reach.STATIONS
                    player != null || offer.keys || offer.session && !isShut -> Reach.KEYS
                    else -> Reach.OPEN
                },
                playing = player?.isPlayingOrUnknown,
                starting = isStarting || wanted != null,
                asking = isAsking,
                title = player?.song?.title,
                stations = stations,
                station = wanted?.id ?: player?.takeIf { it.isPlaying }?.stationId(),
                refused = refused,
                hasAccess = hasAccess,
                isOwn = chosen == OwnRadio.PACKAGE,
                trouble = player?.takeIf { it.isPlaying }?.trouble,
            )
        }
        news.value++
        if (mutableRadio.value?.playing == true && before != true) onStarted()
    }

    /** Some apps have other ids for what they play than for their list. */
    private fun Player.stationId(): String? =
        (stations.firstOrNull { it.id == mediaId } ?: stations.firstOrNull { it.name == song?.title })?.id

    /** The way of a car: the app starts if it has to, and tells about itself without notification access. Null: it refuses. */
    private suspend fun link(): Player? = linking.withLock {
        val packageName = chosen ?: return null
        if (linked == null && offer.session) {
            val token = withTimeoutOrNull(WAKE_WITHIN_MS) { waker.connect(packageName) }
            isShut = token == null
            linked = token?.let(controllerOf)
            if (token == null) waker.release()
            follow(active)
        }
        players.firstOrNull { it.controller == linked }
    }

    /** Asks for the stations, and keeps them up to date until it is cancelled. */
    suspend fun browse() {
        if (!isStillThere()) return
        isBrowsing = true
        isAsking = offer.session && stations.isEmpty()
        refused = null
        publish()
        try {
            if (link() == null) {
                stations = emptyList()
                return
            }
            coroutineScope {
                launch {
                    // An app that has just been started may first say that it has none.
                    delay(ANSWER_WITHIN_MS)
                    isAsking = false
                    publish()
                }
                waker.stations().collect {
                    stations = it
                    if (it.isNotEmpty()) isAsking = false
                    publish()
                }
            }
        } finally {
            isBrowsing = false
            isAsking = false
            refused = null
            publish()
        }
    }

    /** Whether the app plays, which it tells after connecting to it. If not, it is let go at once. Null: it does not tell. */
    suspend fun ask(): Boolean? {
        current()?.isPlayingOrUnknown?.let { return it }
        // Android then lists every app that has a session, so there is nothing more to find out.
        if (hasAccess) return null
        val wasLinked = linked != null
        val isPlaying = link()?.isPlayingOrUnknown
        if (isPlaying != true && !wasLinked && !isBrowsing && !isStarting && wanted == null) {
            letGo()
            follow(active)
        }
        return isPlaying
    }

    /** False: the app did not play it, and [Radio.refused] says so. */
    suspend fun play(station: Station): Boolean {
        if (!isStillThere()) return false
        if (wanted == station) return true
        wanted = station
        refused = null
        publish()
        var worked = false
        try {
            worked = withTimeoutOrNull(WAKE_WITHIN_MS) {
                val player = link() ?: return@withTimeoutOrNull false
                val wasPlaying = player.isPlaying
                val before = player.mediaId to player.song?.title
                tune(player.controller, station.id)
                // If another one played already, that it still does says nothing.
                news.first {
                    player.isPlaying && (player.mediaId == station.id || !wasPlaying || before != player.mediaId to player.song?.title)
                }
                true
            } ?: false
            if (wanted == station && !worked) refused = station
            report("a station", worked)
        } finally {
            // The driver may have tapped on another one meanwhile.
            if (wanted == station) wanted = null
            publish()
        }
        return worked
    }

    /** False: it does not play. An app that does not tell whether it does is only asked, and that counts as true. */
    suspend fun play(): Boolean {
        if (!isStillThere()) return false
        if (isStarting) return true
        isStarting = true
        refused = null
        publish()
        try {
            val within = if (current() != null) ANSWER_WITHIN_MS else WAKE_WITHIN_MS
            val player = current() ?: link()
            if (player == null) {
                val isAsked = knock(KeyEvent.KEYCODE_MEDIA_PLAY)
                if (isAsked) expect()
                report("play", isAsked.takeUnless { it })
                return isAsked
            }
            expect()
            press(player, KeyEvent.KEYCODE_MEDIA_PLAY)
            withTimeoutOrNull(within) { news.first { player.isPlaying } }
            val worked = player.isPlayingOrUnknown
            report("play", worked)
            return worked != false
        } finally {
            isStarting = false
            publish()
        }
    }

    private fun expect() {
        wasAskedToPlay = true
        askedAtMs = SystemClock.elapsedRealtime()
    }

    fun pause() {
        wasAskedToPlay = false
        askedAtMs = null
        command(KeyEvent.KEYCODE_MEDIA_PAUSE)
    }

    /**
     * For the end of the drive, by a remote that was not started. The own radio is asked even if nothing is heard, as it may be
     * waiting for the network. Any other one only if it may be what is heard, so that none is woken for nothing.
     */
    suspend fun pauseForGood() {
        start()
        try {
            if (chosen == null || chosen != OwnRadio.PACKAGE && !isHeard()) return
            if (ask() != true) return
            pause()
            val worked = withTimeoutOrNull(ANSWER_WITHIN_MS) { news.first { current()?.isPlaying != true } } != null
            report("pause at the end of the drive", worked)
        } finally {
            stop()
        }
    }

    /** Pause or play. If the app does not tell whether it plays, the opposite of the last command. */
    suspend fun toggle(): Boolean {
        if (!isStillThere()) return false
        if (isStarting) return true
        val isPlaying = (current() ?: link())?.isPlayingOrUnknown ?: (wasAskedToPlay || isHeard())
        if (!isPlaying) return play()
        pause()
        return true
    }

    fun next() = command(KeyEvent.KEYCODE_MEDIA_NEXT)

    fun previous() = command(KeyEvent.KEYCODE_MEDIA_PREVIOUS)

    /** The driver opens the app itself. */
    fun isOpened() = expect()

    private fun isHeard() = audio.activePlaybackConfigurations.isMusicHeard()

    private fun command(code: Int) {
        val player = current()
        when {
            player != null -> press(player, code)
            // Players that are built with Media3 take no key but play the way it is sent below. Android gives these to the
            // app that is heard. When none is, it would give them to a player that was heard before the radio.
            isHeard() -> events(code).forEach(audio::dispatchMediaKeyEvent)
            else -> knock(code)
        }
    }

    private fun press(player: Player, code: Int) = events(code).forEach { send(player.controller, it) }

    private fun knock(code: Int): Boolean {
        val packageName = chosen ?: return false
        return events(code).map { waker.knock(packageName, it) }.all { it }
    }

    private fun events(code: Int) = listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).map { KeyEvent(it, code) }

    /** Which app, and whether it did it. Never what it plays. */
    private fun report(command: String, worked: Boolean?) {
        val result = when (worked) {
            true -> "worked"
            false -> "had no effect"
            null -> "was sent, and the app does not tell"
        }
        context.log("radio: $command to $chosen $result, access: $hasAccess")
    }
}
