package app.btgpsdeck.deck

import android.Manifest.permission.BLUETOOTH_CONNECT
import android.Manifest.permission.POST_NOTIFICATIONS
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import app.btgpsdeck.core.GpsState
import app.btgpsdeck.core.SignalState
import app.btgpsdeck.deck.link.PhoneChoice
import app.btgpsdeck.deck.places.OrganicMaps
import app.btgpsdeck.deck.places.PlacesScreen
import app.btgpsdeck.deck.places.SavedPlaces
import app.btgpsdeck.deck.setup.SetupScreen
import app.btgpsdeck.deck.setup.hasTurkishVoice
import app.btgpsdeck.deck.setup.missingSettings
import app.btgpsdeck.deck.setup.nameOf
import app.btgpsdeck.deck.setup.settingsPage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Setup, state of the bridge, and the way to the map. The real deck screen comes in Phase 3. */
class MainActivity : ComponentActivity() {
    private val choice by lazy { PhoneChoice(this) }
    private val map: MapLauncher by lazy { OrganicMaps(this) }
    private val store: PlaceStore by lazy { SavedPlaces(this) }
    private var screen by mutableStateOf(Screen.STATUS)

    /** Goes up whenever the user comes back from another screen. */
    private var visit by mutableIntStateOf(0)

    /** Goes up even after a dialog or the notification shade, where settings can change too. */
    private var look by mutableIntStateOf(0)

    private val askForPermissions = registerForActivityResult(RequestMultiplePermissions()) { connectOrAsk() }

    private enum class Screen { STATUS, NEEDS_PERMISSION, SETUP, CHOOSE_PHONE, PLACES }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openSetupIfAsked(intent)
        setContent {
            // Out here, so that no screen starts with an empty list and fills up a moment later.
            val places by store.places.collectAsState(emptyList())
            // Each screen starts at its top.
            key(screen) {
                Column(
                    Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(32.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Content(places)
                }
            }
        }
    }

    /** Also runs when the user comes back from pairing or from the developer options. */
    override fun onStart() {
        super.onStart()
        connectOrAsk()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openSetupIfAsked(intent)
    }

    private fun openSetupIfAsked(intent: Intent) {
        if (intent.action == ACTION_SETUP) screen = Screen.SETUP
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) look++
    }

    private fun connectOrAsk() {
        visit++
        when {
            !mayUseBluetooth() -> screen = Screen.NEEDS_PERMISSION
            // The service's own source, so that a replay counts as chosen.
            DeckLinkService.findSource(this) == null -> if (screen != Screen.CHOOSE_PHONE) screen = Screen.SETUP
            else -> {
                DeckLinkService.start(this)
                if (screen == Screen.NEEDS_PERMISSION) screen = Screen.STATUS
            }
        }
    }

    private fun mayUseBluetooth() =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || checkSelfPermission(BLUETOOTH_CONNECT) == PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // Only called when mayUseBluetooth.
    private fun pairedPhones(): List<BluetoothDevice> =
        getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty().sortedBy { it.name }

    @Composable
    private fun Content(places: List<Place>) {
        val state by DeckLinkService.state.collectAsState()
        // The service hears about Bluetooth and the mock location app while this screen is open.
        val missing = remember(visit, look, state.bluetoothOff, state.sink) { missingSettings(this) }
        val phoneChosen = SetupItem.PHONE_CHOSEN !in missing
        val back = if (phoneChosen) Screen.STATUS else Screen.SETUP
        BackHandler(screen != Screen.NEEDS_PERMISSION && screen != back) { screen = back }

        when (screen) {
            Screen.STATUS -> Status(state, places, missing)
            Screen.NEEDS_PERMISSION -> {
                Label(stringResource(R.string.bluetooth_permission))
                BigButton(stringResource(R.string.allow)) {
                    askForPermissions.launch(arrayOf(BLUETOOTH_CONNECT, POST_NOTIFICATIONS))
                }
            }
            Screen.SETUP -> {
                val voice by produceState<Boolean?>(null, visit) {
                    // Loading the speech engine takes a while, so not after every look.
                    value = null
                    value = hasTurkishVoice(this@MainActivity)
                }
                SetupScreen(
                    missing, voice, ::open,
                    choosePhone = { screen = Screen.CHOOSE_PHONE },
                    done = { screen = Screen.STATUS }.takeIf { phoneChosen },
                )
            }
            Screen.CHOOSE_PHONE -> ChoosePhone(remember(visit, look, state.bluetoothOff) { pairedPhones() })
            Screen.PLACES -> PlacesScreen(
                places, state.lastFix,
                save = { lifecycleScope.launch { store.save(it) } },
                remove = { lifecycleScope.launch { store.remove(it) } },
                back = { screen = Screen.STATUS },
            )
        }
    }

    @Composable
    private fun Status(state: DeckState, places: List<Place>, missing: Set<SetupItem>) {
        if (state.phoneName == null) {
            Label(stringResource(R.string.stopped), size = 48.sp)
            BigButton(stringResource(R.string.connect), onClick = ::connectOrAsk)
        } else {
            Bridge(state)
        }
        BigButton(stringResource(R.string.open_map)) { if (!map.openMap()) screen = Screen.SETUP }
        for (place in places) BigButton(place.name) { if (!map.openPlace(place)) screen = Screen.SETUP }
        BigButton(stringResource(R.string.edit_places)) { screen = Screen.PLACES }
        if (missing.isEmpty()) {
            BigButton(stringResource(R.string.setup)) { screen = Screen.SETUP }
        } else {
            val names = missing.joinToString { nameOf(it, this) }
            BigButton(stringResource(R.string.setup_missing_items, names), WARNING) { screen = Screen.SETUP }
        }
        BigButton(stringResource(R.string.change_phone)) { screen = Screen.CHOOSE_PHONE }
        BigButton(stringResource(R.string.share_log), onClick = ::shareLog)
    }

    @Composable
    private fun Bridge(state: DeckState) {
        Label(
            stringResource(
                if (state.bluetoothOff) {
                    R.string.bluetooth_off
                } else {
                    when (state.signal) {
                        SignalState.NO_LINK -> R.string.signal_no_link
                        SignalState.WAITING -> R.string.signal_waiting
                        SignalState.LIVE -> R.string.signal_live
                        SignalState.WARNING -> R.string.signal_warning
                        SignalState.LOST -> R.string.signal_lost
                    }
                },
            ),
            size = 48.sp,
        )
        state.phoneName?.let { Label(it) }
        if (state.bluetoothOff) {
            Label(stringResource(R.string.bluetooth_off_hint), WARNING)
        } else if (state.signal == SignalState.NO_LINK) {
            // It searches on, but by now the phone may need a hand.
            val silent by produceState(false) {
                delay(HINT_AFTER_MS)
                value = true
            }
            if (silent) Label(stringResource(R.string.phone_silent), WARNING)
        }
        when (state.phoneGps) {
            GpsState.DISABLED -> Label(stringResource(R.string.gps_disabled), WARNING)
            GpsState.NO_PERMISSION -> Label(stringResource(R.string.gps_no_permission), WARNING)
            GpsState.SEARCHING, GpsState.FIXED, null -> Unit
        }
        if (state.sink == SinkResult.NOT_ALLOWED) Label(stringResource(R.string.mock_not_allowed), WARNING)
    }

    @SuppressLint("MissingPermission") // Only shown when mayUseBluetooth.
    @Composable
    private fun ChoosePhone(phones: List<BluetoothDevice>) {
        Label(stringResource(R.string.choose_phone), size = 32.sp)
        if (phones.isEmpty()) {
            Label(stringResource(R.string.no_paired_phone))
            BigButton(stringResource(R.string.setup_bluetooth_button)) {
                settingsPage(SetupItem.BLUETOOTH, this)?.let(::open)
            }
        }
        for (phone in phones) {
            val name = phone.name ?: phone.address
            BigButton(name) {
                choice.save(phone.address, name)
                screen = if (missingSettings(this).isEmpty()) Screen.STATUS else Screen.SETUP
                connectOrAsk()
            }
        }
    }

    /** A manufacturer may leave a settings page out, or keep it for its own apps. */
    private fun open(page: Intent) {
        try {
            startActivity(page)
            return
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) {
        }
        Toast.makeText(this, R.string.cannot_open, Toast.LENGTH_LONG).show()
    }

    private fun shareLog() {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, eventLog().read())
        startActivity(Intent.createChooser(send, null))
    }

    companion object {
        /** Opens the setup, whatever was on the screen before. */
        internal const val ACTION_SETUP = "app.btgpsdeck.deck.SETUP"
    }
}

/** The call that wakes the phone fails and the next one connects, so a healthy phone needs well under a minute. */
private const val HINT_AFTER_MS = 60_000L
