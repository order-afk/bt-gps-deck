package app.btgpsdeck.deck.setup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import app.btgpsdeck.core.Maker
import app.btgpsdeck.core.makerOf
import app.btgpsdeck.deck.R
import app.btgpsdeck.deck.SetupItem
import app.btgpsdeck.deck.ui.BigButton
import app.btgpsdeck.deck.ui.Label
import app.btgpsdeck.deck.ui.LocalDeckColors

/** The texts for one item: what it is called, what is wrong when it is missing, and the button for that. */
private class Help(val name: Int, val text: Int, val button: Int)

private fun help(item: SetupItem, context: Context) = when (item) {
    SetupItem.BLUETOOTH ->
        Help(R.string.setup_bluetooth, R.string.setup_bluetooth_help, R.string.setup_bluetooth_button)
    SetupItem.PHONE_CHOSEN -> Help(R.string.setup_phone, R.string.setup_phone_help, R.string.setup_phone_button)
    SetupItem.LOCATION -> Help(R.string.setup_location, R.string.setup_location_help, R.string.setup_location_button)
    SetupItem.MOCK_LOCATION_APP -> if (hasDeveloperOptions(context)) {
        Help(R.string.setup_mock, R.string.setup_mock_help, R.string.setup_mock_button)
    } else {
        Help(R.string.setup_mock, R.string.setup_developer_help, R.string.setup_developer_button)
    }
    SetupItem.ORGANIC_MAPS -> Help(R.string.setup_maps, R.string.setup_maps_help, R.string.setup_maps_button)
    SetupItem.VOICE -> Help(R.string.setup_voice, R.string.setup_voice_help, R.string.setup_voice_button)
    SetupItem.BATTERY_EXEMPTION -> Help(R.string.setup_battery, R.string.setup_battery_help, R.string.setup_battery_button)
}

fun nameOf(item: SetupItem, context: Context): String = context.getString(help(item, context).name, context.voiceName)

/**
 * Every setting as done or missing. [voice] is null until the speech engine has answered. [phone] is the name of
 * the chosen one, and [degrees] the temperature of the battery while the bridge runs. [mayNameSongs], [maySetBrightness]
 * and [mayCoverMap] are optional, and so never missing. [player] is the chosen music app and [radio] the one for the radio,
 * if there is one. [done] is null while there is nothing to go back to.
 */
@Composable
internal fun SetupScreen(
    missing: Set<SetupItem>,
    voice: Boolean?,
    phone: String?,
    degrees: Int?,
    mayNameSongs: Boolean,
    maySetBrightness: Boolean,
    mayCoverMap: Boolean,
    player: String?,
    radio: String?,
    open: (Intent) -> Unit,
    choosePhone: () -> Unit,
    choosePlayer: () -> Unit,
    chooseRadio: () -> Unit,
    shareLog: () -> Unit,
    done: (() -> Unit)?,
) {
    val context = LocalContext.current
    val thisApp = Uri.fromParts("package", context.packageName, null)
    Label(stringResource(R.string.setup), size = 32.sp)
    if (done != null) BigButton(stringResource(R.string.done), onClick = done)
    for (item in SetupItem.entries) {
        val help = help(item, context)
        // Only the voice has a place for the language in its texts.
        val name = stringResource(help.name, context.voiceName)
        val isDone = if (item == SetupItem.VOICE) voice else item !in missing
        if (isDone != false) {
            Label(stringResource(if (isDone == null) R.string.item_checking else R.string.item_done, name))
            continue
        }
        Label(stringResource(R.string.item_missing, name), LocalDeckColors.current.alert)
        Label(stringResource(help.text, context.voiceName))
        BigButton(stringResource(help.button)) { settingsPage(item, context)?.let(open) ?: choosePhone() }
        if (item == SetupItem.VOICE) {
            BigButton(stringResource(R.string.setup_voice_install)) {
                open(webPage("https://f-droid.org/packages/com.reecedunn.espeak/"))
            }
        }
    }

    Label(stringResource(R.string.setup_by_hand), size = 24.sp)
    val maker = makerOf(Build.MANUFACTURER, Build.BRAND)
    Label(stringResource(keepAliveHelp(maker)))
    Label(stringResource(R.string.setup_keep_alive_radio))
    // The makers' own pages cannot be opened from another app, so it is the closest one of Android.
    if (maker.onAppPage) {
        BigButton(stringResource(R.string.setup_restricted_button)) { open(appInfoPage(context)) }
    } else {
        BigButton(stringResource(R.string.setup_keep_alive_button)) { open(Intent(Settings.ACTION_SETTINGS)) }
    }
    Label(stringResource(R.string.setup_map_voice, context.voiceName))

    Label(stringResource(R.string.setup_music), size = 24.sp)
    Label(stringResource(R.string.player_now, player ?: stringResource(R.string.player_automatic)))
    BigButton(stringResource(R.string.player_choose), onClick = choosePlayer)
    if (mayNameSongs) {
        Label(stringResource(R.string.item_done, stringResource(R.string.setup_songs)))
    } else {
        Label(stringResource(R.string.setup_songs_help))
        BigButton(stringResource(R.string.setup_songs_button)) { open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        if (mayLockSongs) RestrictedSettings(open)
    }
    if (maySetBrightness) {
        Label(stringResource(R.string.item_done, stringResource(R.string.setup_brightness)))
    } else {
        Label(stringResource(R.string.setup_brightness_help))
        BigButton(stringResource(R.string.setup_brightness_button)) {
            open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, thisApp))
        }
    }

    Label(stringResource(R.string.setup_radio), size = 24.sp)
    Label(stringResource(R.string.radio_now, radio ?: stringResource(R.string.radio_none)))
    BigButton(stringResource(R.string.radio_choose), onClick = chooseRadio)

    Label(stringResource(R.string.setup_buttons_title), size = 24.sp)
    if (mayCoverMap) {
        Label(stringResource(R.string.item_done, stringResource(R.string.setup_buttons)))
    } else {
        Label(stringResource(R.string.setup_buttons_help))
        BigButton(stringResource(R.string.setup_buttons_button)) { open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, thisApp)) }
        if (mayLockMapButtons) RestrictedSettings(open)
    }

    Label(stringResource(R.string.setup_home), size = 24.sp)
    Label(stringResource(R.string.setup_home_help))
    BigButton(stringResource(R.string.setup_home_button)) { open(Intent(Settings.ACTION_HOME_SETTINGS)) }

    Label(stringResource(R.string.setup_now), size = 24.sp)
    if (phone != null) {
        Label(stringResource(R.string.chosen_phone, phone))
        BigButton(stringResource(R.string.change_phone), onClick = choosePhone)
    }
    if (degrees != null) Label(stringResource(R.string.tablet_temperature, degrees))
    BigButton(stringResource(R.string.share_log), onClick = shareLog)
}

private fun keepAliveHelp(maker: Maker) = when (maker) {
    Maker.HUAWEI -> R.string.keep_alive_huawei
    Maker.SAMSUNG -> R.string.keep_alive_samsung
    Maker.XIAOMI -> R.string.keep_alive_xiaomi
    Maker.LENOVO -> R.string.keep_alive_lenovo
    Maker.OTHER -> R.string.keep_alive_other
}

/** The way past the lock of Android 13 and later. Below the button that leads to the switch, as that comes first. */
@Composable
private fun RestrictedSettings(open: (Intent) -> Unit) {
    val context = LocalContext.current
    Label(stringResource(R.string.setup_restricted_help))
    BigButton(stringResource(R.string.setup_restricted_button)) { open(appInfoPage(context)) }
}
