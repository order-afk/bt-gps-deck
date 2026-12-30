package app.btgpsdeck.radio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/**
 * Who may be heard. A quieter radio is not enough under spoken directions, as the station may be speaking too. So it is mute
 * for them, and Android must not make it quieter on its own. While it is mute the stream goes on, so that it stays live.
 */
internal class SoundFocus(
    private val context: Context,
    private val onMute: (Boolean) -> Unit,
    /** Another player has started, or the cable was pulled out. */
    private val onLost: () -> Unit,
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var isHeld = false

    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
        )
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener(::onChange, Handler(Looper.getMainLooper()))
        .build()

    private val onCablePulled = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onLost()
    }

    private fun onChange(change: Int) {
        if (!isHeld) return
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> onMute(false)
            AudioManager.AUDIOFOCUS_LOSS -> onLost()
            else -> onMute(true)
        }
    }

    /** False: not now, as during a call. */
    fun take(): Boolean {
        if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        if (!isHeld) context.registerReceiver(onCablePulled, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        isHeld = true
        return true
    }

    fun give() {
        if (!isHeld) return
        isHeld = false
        context.unregisterReceiver(onCablePulled)
        audio.abandonAudioFocusRequest(request)
    }
}
