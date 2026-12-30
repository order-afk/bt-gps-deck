package app.btgpsdeck.deck.music

import android.content.Context
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import app.btgpsdeck.core.OwnRadio
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class Source { MUSIC, RADIO }

/**
 * Music and radio share one place, on the home screen and over the map. It belongs to the one that was started last. Without a
 * chosen radio app that is always the music.
 *
 * Only for the main thread, like the two remotes.
 */
internal class SoundRemote(
    context: Context,
    private val scope: CoroutineScope,
    val music: MusicRemote = MusicRemote(context),
    val radio: RadioRemote = RadioRemote(context),
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val preferences = context.getSharedPreferences("music", Context.MODE_PRIVATE)
    private val mutableSource = MutableStateFlow(Source.MUSIC)
    val source: StateFlow<Source> = mutableSource.asStateFlow()

    private var isListening = false
    private var isHeard = false
    private var asking: Job? = null

    private val onPlayback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) {
            val wasHeard = isHeard
            isHeard = configs.isMusicHeard()
            if (isHeard && !wasHeard) whoIsHeard(isNew = true)
        }
    }

    init {
        music.onStarted = { tell(Source.MUSIC) }
        radio.onStarted = { tell(Source.RADIO) }
    }

    fun start() {
        radio.start()
        music.radio = radio.chosen
        music.start()
        val last = if (preferences.getBoolean("radio_last", false)) Source.RADIO else Source.MUSIC
        val isRadioOn = radio.radio.value?.playing == true
        turnTo(if (isRadioOn == music.isKnownToPlay) last else if (isRadioOn) Source.RADIO else Source.MUSIC)
        isListening = true
        audio.registerAudioPlaybackCallback(onPlayback, Handler(Looper.getMainLooper()))
        isHeard = audio.activePlaybackConfigurations.isMusicHeard()
        if (isHeard) {
            whoIsHeard(isNew = false)
        } else if (source.value == Source.RADIO && radio.chosen == OwnRadio.PACKAGE) {
            // The own radio may be on while silent in a tunnel; ask it without switching to music if paused.
            asking?.cancel()
            asking = scope.launch { radio.ask() }
        }
    }

    fun stop() {
        isListening = false
        asking?.cancel()
        audio.unregisterAudioPlaybackCallback(onPlayback)
        radio.stop()
        music.stop()
    }

    fun chooseMusic(packageName: String?) = music.choose(packageName)

    fun chooseRadio(packageName: String?) {
        radio.choose(packageName)
        turnTo(if (radio.radio.value?.playing == true) Source.RADIO else Source.MUSIC)
    }

    /** An app says that it has begun to play. One that was chosen for both cannot say as which. */
    private fun tell(started: Source) {
        if (isListening && radio.chosen != music.chosen) turnTo(started)
    }

    private fun turnTo(source: Source) {
        val next = if (radio.chosen == null) Source.MUSIC else source
        if (radio.chosen != null) preferences.edit { putBoolean("radio_last", next == Source.RADIO) }
        mutableSource.value = next
        music.radio = radio.chosen
        music.isRadioHeard = next == Source.RADIO
    }

    /** Android says that music is heard, but not from whom. [isNew]: it has begun just now. */
    private fun whoIsHeard(isNew: Boolean) {
        if (radio.chosen == null || radio.isExpected || radio.radio.value?.playing == true || music.isKnownToPlay) return
        asking?.cancel()
        asking = scope.launch {
            val isRadio = radio.ask()
            if (isRadio == true || radio.isExpected || !music.takesUnknown) return@launch
            // If the radio does not tell, something new is more likely music, as this deck did not start the radio.
            if (isRadio == false || isNew) turnTo(Source.MUSIC)
        }
    }

    /** False: nothing plays, and no player has answered. */
    suspend fun toggleMusic(): Boolean {
        val isStart = !music.music.value.playing
        return music.toggle().also { if (it && isStart) turnTo(Source.MUSIC) }
    }

    suspend fun toggleRadio(): Boolean {
        val wasPlaying = radio.radio.value?.playing == true
        return started(radio.toggle(), !wasPlaying)
    }

    suspend fun playRadio(): Boolean = started(radio.play())

    suspend fun play(station: Station): Boolean = started(radio.play(station))

    /** Its own screen is the only way to start it there, so this counts as started. */
    fun openedRadio() {
        radio.isOpened()
        turnTo(Source.RADIO)
    }

    /** After every command, as it may also have found out that the app was removed. */
    private fun started(worked: Boolean, isStart: Boolean = true): Boolean {
        turnTo(if (worked && isStart) Source.RADIO else source.value)
        return worked
    }
}
