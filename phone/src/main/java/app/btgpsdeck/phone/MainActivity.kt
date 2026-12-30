package app.btgpsdeck.phone

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.BLUETOOTH_CONNECT
import android.Manifest.permission.POST_NOTIFICATIONS
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.btgpsdeck.core.Maker
import app.btgpsdeck.core.makerOf

/** Walks through the one-time setup. After that nobody has to open this app again. */
class MainActivity : ComponentActivity() {
    private val tablets by lazy { Tablets(this) }

    /** What is still missing, read again whenever the user comes back from a dialog or the settings. */
    private var setup by mutableStateOf(Setup())
    private var choosing by mutableStateOf(false)
    private var tabletFailed by mutableStateOf(false)
    private var tabletAsked: String? = null

    private class Setup(
        val bluetooth: Boolean = false,
        val location: Boolean = false,
        val background: Boolean = false,
        val battery: Boolean = false,
        val tablet: Boolean = false,
        val paired: List<BluetoothDevice> = emptyList(),
    ) {
        val isDone = bluetooth && location && background && battery && tablet
    }

    private val askForPermissions = registerForActivityResult(RequestMultiplePermissions()) { refresh() }

    private val confirmTablet = registerForActivityResult(StartIntentSenderForResult()) { result ->
        val address = tabletAsked
        if (result.resultCode == RESULT_OK && address != null && tablets.isChosen(address)) {
            tablets.keepOnly(address)
            choosing = false
        }
        refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tabletAsked = savedInstanceState?.getString(TABLET_ASKED)
        setContent {
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Content()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(TABLET_ASKED, tabletAsked)
    }

    override fun onResume() {
        super.onResume()
        refresh()
        if (setup.bluetooth && setup.tablet) {
            tablets.watch()
            // If HyperOS does not let the tablet wake this app, opening it by hand still works.
            SenderService.start(this, "app opened")
        }
    }

    private fun refresh() {
        val bluetooth = mayUseBluetooth()
        setup = Setup(
            bluetooth = bluetooth,
            location = has(ACCESS_FINE_LOCATION),
            background = has(ACCESS_BACKGROUND_LOCATION),
            battery = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName),
            tablet = tablets.chosen().isNotEmpty(),
            paired = if (bluetooth) pairedDevices() else emptyList(),
        )
    }

    @SuppressLint("MissingPermission") // Only called when mayUseBluetooth.
    private fun pairedDevices(): List<BluetoothDevice> =
        getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty().sortedBy { it.name }

    @Composable
    private fun Content() {
        val connected by SenderService.connected.collectAsState()
        val status = when {
            connected -> R.string.status_connected
            setup.isDone -> R.string.status_ready
            else -> R.string.status_setup
        }
        Label(stringResource(status), size = 24.sp)

        if (!setup.bluetooth) {
            BigButton(stringResource(R.string.step_bluetooth)) {
                askForPermissions.launch(arrayOf(BLUETOOTH_CONNECT, POST_NOTIFICATIONS))
            }
        }
        if (!setup.location) {
            BigButton(stringResource(R.string.step_location)) {
                askForPermissions.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION))
            }
        } else if (!setup.background) {
            // Android shows this one only on its own, after the permission above.
            BigButton(stringResource(R.string.step_background)) {
                askForPermissions.launch(arrayOf(ACCESS_BACKGROUND_LOCATION))
            }
        }
        if (!setup.battery) BigButton(stringResource(R.string.step_battery), ::askForBattery)
        if (setup.bluetooth && (choosing || !setup.tablet)) ChooseTablet()

        KeepAlive()
        if (setup.tablet && !choosing) BigButton(stringResource(R.string.change_tablet)) { choosing = true }
        BigButton(stringResource(R.string.share_log), ::shareLog)
    }

    /** What the app cannot read or ask for itself, in the words of the phone's maker. */
    @Composable
    private fun KeepAlive() {
        val maker = makerOf(Build.MANUFACTURER, Build.BRAND)
        val help = when (maker) {
            Maker.HUAWEI -> R.string.keep_alive_huawei
            Maker.SAMSUNG -> R.string.keep_alive_samsung
            Maker.XIAOMI -> R.string.keep_alive_xiaomi
            Maker.LENOVO -> R.string.keep_alive_lenovo
            Maker.OTHER -> R.string.keep_alive_other
        }
        Label(stringResource(help))
        BigButton(stringResource(if (maker.onAppPage) R.string.open_app_info else R.string.open_settings)) {
            startActivity(
                if (maker.onAppPage) Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri())
                else Intent(Settings.ACTION_SETTINGS),
            )
        }
    }

    @SuppressLint("MissingPermission") // Only shown when mayUseBluetooth.
    @Composable
    private fun ChooseTablet() {
        Label(stringResource(R.string.step_tablet), size = 24.sp)
        if (setup.paired.isEmpty()) Label(stringResource(R.string.no_paired_tablet))
        if (tabletFailed) Label(stringResource(R.string.tablet_failed), WARNING)
        for (device in setup.paired) BigButton(device.name ?: device.address) { choose(device) }
    }

    /** Android asks the user once more, and from then on lets this tablet wake the app. */
    private fun choose(tablet: BluetoothDevice) {
        tabletFailed = false
        tabletAsked = tablet.address
        if (tablets.isChosen(tablet.address)) {
            tablets.keepOnly(tablet.address)
            choosing = false
            return
        }
        val onlyThisOne = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothDeviceFilter.Builder().setAddress(tablet.address).build())
            .setSingleDevice(true)
            .build()
        val callback = object : CompanionDeviceManager.Callback() {
            // Newer versions call onAssociationPending, which leads here too.
            @Deprecated("Needed below API 33")
            override fun onDeviceFound(dialog: IntentSender) =
                confirmTablet.launch(IntentSenderRequest.Builder(dialog).build())

            override fun onFailure(error: CharSequence?) {
                log("tablet not chosen: $error")
                tabletFailed = true
            }
        }
        getSystemService(CompanionDeviceManager::class.java)?.associate(onlyThisOne, callback, null)
    }

    @SuppressLint("BatteryLife") // Being there when the tablet calls is all this app does. It is not on Google Play.
    private fun askForBattery() =
        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri()))

    private fun packageUri() = Uri.fromParts("package", packageName, null)

    private fun shareLog() {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, eventLog().read())
        startActivity(Intent.createChooser(send, null))
    }

    private companion object {
        const val TABLET_ASKED = "tablet asked"
    }
}

private val WARNING = Color(0xFFFFB74D)

@Composable
private fun Label(text: String, color: Color = Color.White, size: TextUnit = 18.sp) {
    BasicText(text, style = TextStyle(color = color, fontSize = size))
}

@Composable
private fun BigButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).background(Color(0xFF37474F))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 24.dp, vertical = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Label(text)
    }
}
