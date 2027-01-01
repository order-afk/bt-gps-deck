package app.btgpsdeck.deck.music

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val STREAM = AudioManager.STREAM_MUSIC

/** The directions use the same volume, so a driver who slides it to the bottom must still hear them. */
private const val LEAST_VOLUME = 1

/** Of 255. Darker ones can no longer be read, so nobody would find the bar again. */
private const val LEAST_BRIGHTNESS = 8
private const val MOST_BRIGHTNESS = 255

/** The volume and the brightness of the tablet, from 0 to 1, for the two tall bars. */
internal class Levels(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val settings = context.contentResolver

    var volume by mutableFloatStateOf(0f)
        private set

    /** Null: Android does not let this app change it. */
    var brightness by mutableStateOf<Float?>(null)
        private set

    private val onChange = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = read()
    }

    /** The values were just read, and nothing was listening since: [start] need not ask again. */
    private var isFresh = false

    init {
        read()
        isFresh = true
    }

    /**
     * Follows the buttons at the edge of the tablet, and Android's own bars. Without a narrower address than all of the
     * system settings: the keys of a tablet may change the volume there under any name, as it is on the Huawei.
     */
    fun start() {
        settings.registerContentObserver(Settings.System.CONTENT_URI, true, onChange)
        if (!isFresh) read()
        isFresh = false
    }

    fun stop() {
        settings.unregisterContentObserver(onChange)
        isFresh = false
    }

    /** Any change of the system settings comes here, most of them not ours: the state only changes with a new value. */
    private fun read() {
        val most = audio.getStreamMaxVolume(STREAM)
        val level = ((audio.getStreamVolume(STREAM) - LEAST_VOLUME).toFloat() / (most - LEAST_VOLUME)).coerceIn(0f, 1f)
        if (level != volume) volume = level
        val shown = if (Settings.System.canWrite(context)) {
            val value = Settings.System.getInt(settings, Settings.System.SCREEN_BRIGHTNESS, MOST_BRIGHTNESS)
            val share = (value - LEAST_BRIGHTNESS).toFloat() / (MOST_BRIGHTNESS - LEAST_BRIGHTNESS)
            // The eye sees the steps between dark ones best, so they get more of the bar.
            sqrt(share.coerceIn(0f, 1f))
        } else {
            null
        }
        if (shown != brightness) brightness = shown
    }

    fun changeVolume(level: Float) {
        val most = audio.getStreamMaxVolume(STREAM)
        val value = LEAST_VOLUME + (level.coerceIn(0f, 1f) * (most - LEAST_VOLUME)).roundToInt()
        try {
            if (value != audio.getStreamVolume(STREAM)) audio.setStreamVolume(STREAM, value, 0)
        } catch (_: SecurityException) {
            // Do not disturb may forbid it. The bar then stays where it is.
        }
        read()
    }

    fun changeBrightness(level: Float) {
        if (!Settings.System.canWrite(context)) return
        val share = level.coerceIn(0f, 1f)
        val value = LEAST_BRIGHTNESS + (share * share * (MOST_BRIGHTNESS - LEAST_BRIGHTNESS)).roundToInt()
        // Otherwise the tablet would take it back at once.
        Settings.System.putInt(
            settings, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
        )
        Settings.System.putInt(settings, Settings.System.SCREEN_BRIGHTNESS, value)
        read()
    }
}
