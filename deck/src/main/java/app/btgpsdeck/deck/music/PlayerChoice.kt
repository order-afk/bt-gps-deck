package app.btgpsdeck.deck.music

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.service.media.MediaBrowserService
import androidx.core.content.edit
import app.btgpsdeck.core.OwnRadio

/** The one app that the music buttons are for, if the user wants only one, or the one for the radio. */
internal class PlayerChoice(private val context: Context, private val key: String = MUSIC) {
    private val preferences = context.getSharedPreferences("music", Context.MODE_PRIVATE)

    /** Null: none, which is a choice too. */
    fun save(packageName: String?) = preferences.edit { putString(key, packageName ?: NONE) }

    /**
     * Null: none. An app that was removed counts as never chosen. For the radio, the one that belongs to the deck then takes
     * its place, if it is installed.
     */
    fun load(): String? {
        val saved = preferences.getString(key, null)
        if (saved == NONE) return null
        return saved?.takeIf { context.nameOfApp(it) != null } ?: OwnRadio.PACKAGE.takeIf { key == RADIO && context.isOurs(it) }
    }

    internal companion object {
        const val MUSIC = "player"
        const val RADIO = "radio"
        private const val NONE = ""
    }
}

/** Installed, and signed like this app. A name alone can be taken by anybody. */
internal fun Context.isOurs(other: String): Boolean =
    packageManager.checkSignatures(packageName, other) == PackageManager.SIGNATURE_MATCH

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
