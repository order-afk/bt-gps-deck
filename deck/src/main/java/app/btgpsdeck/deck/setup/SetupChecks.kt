package app.btgpsdeck.deck.setup

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import app.btgpsdeck.deck.DeckLinkService
import app.btgpsdeck.deck.SetupItem
import app.btgpsdeck.deck.link.PositionSource
import app.btgpsdeck.deck.places.OrganicMaps

/**
 * Everything that can be read at once. [SetupItem.VOICE] never shows up here: see [hasVoice]. It asks Android much, so not
 * on the main thread. A caller that knows the chosen phone already gives it as [source].
 */
fun missingSettings(context: Context, source: PositionSource? = DeckLinkService.findSource(context)): Set<SetupItem> {
    return buildSet {
        val bluetoothOn = context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
        if (!bluetoothOn && source?.needsBluetooth != false) add(SetupItem.BLUETOOTH)
        if (source == null) add(SetupItem.PHONE_CHOSEN)
        if (!context.getSystemService(LocationManager::class.java).isLocationEnabled) add(SetupItem.LOCATION)
        if (!context.isMockLocationApp()) add(SetupItem.MOCK_LOCATION_APP)
        if (!OrganicMaps(context).isInstalled()) add(SetupItem.ORGANIC_MAPS)
        val power = context.getSystemService(PowerManager::class.java)
        if (!power.isIgnoringBatteryOptimizations(context.packageName)) add(SetupItem.BATTERY_EXEMPTION)
    }
}

private fun Context.isMockLocationApp() = getSystemService(AppOpsManager::class.java)
    .checkOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED

/** Until they are switched on, the page of the developer options does not open. */
fun hasDeveloperOptions(context: Context) =
    Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0

/** Where [item] can be put right. Null: in this app, by choosing a phone. */
@SuppressLint("BatteryLife") // Running behind the map for a whole drive is all this app does. It is not on Google Play.
fun settingsPage(item: SetupItem, context: Context): Intent? = when (item) {
    SetupItem.BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
    SetupItem.PHONE_CHOSEN -> null
    SetupItem.LOCATION -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
    SetupItem.MOCK_LOCATION_APP -> Intent(
        if (hasDeveloperOptions(context)) {
            Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
        } else {
            Settings.ACTION_DEVICE_INFO_SETTINGS
        },
    )
    SetupItem.ORGANIC_MAPS -> webPage("https://organicmaps.app/")
    SetupItem.VOICE -> Intent("com.android.settings.TTS_SETTINGS") // Organic Maps opens the same one.
    SetupItem.BATTERY_EXEMPTION -> Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", context.packageName, null),
    )
}

/**
 * Android locks these two for an app that was installed from a file, until the user allows "restricted settings". Whether it
 * did so here cannot be read. The menu for it is on [appInfoPage], but only after the locked switch was tapped once.
 */
internal val mayLockSongs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
internal val mayLockMapButtons = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM

fun appInfoPage(context: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

/** The tablet's browser opens it, as this app has no internet. */
fun webPage(address: String) = Intent(Intent.ACTION_VIEW, Uri.parse(address))
