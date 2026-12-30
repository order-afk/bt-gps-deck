package app.btgpsdeck.deck.music

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.service.media.MediaBrowserService
import androidx.core.content.edit

/** The one app that the music buttons are for, if the user wants only one, or the one for the radio. */
internal class PlayerChoice(private val context: Context, private val key: String = MUSIC) {
    private val preferences = context.getSharedPreferences("music", Context.MODE_PRIVATE)

    fun save(packageName: String?) = preferences.edit { putString(key, packageName) }

    /** Null: none was chosen. So it is again when the app was removed. */
    fun load(): String? = preferences.getString(key, null)?.takeIf { context.nameOfApp(it) != null }

    internal companion object {
        const val MUSIC = "player"
        const val RADIO = "radio"
    }
}

/** Null: it is not installed. */
internal fun Context.nameOfApp(packageName: String): String? = try {
    packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
} catch (_: PackageManager.NameNotFoundException) {
    null
}

/** Every app that takes the keys of a headset, or offers itself to a car. Most of them play music, some are a radio. */
internal fun Context.playerPackages(): Set<String> {
    val receivers = packageManager.queryBroadcastReceivers(Intent(Intent.ACTION_MEDIA_BUTTON), 0)
    val services = packageManager.queryIntentServices(Intent(MediaBrowserService.SERVICE_INTERFACE), 0)
    return (receivers.map { it.activityInfo.packageName } + services.map { it.serviceInfo.packageName }).toSet()
}
