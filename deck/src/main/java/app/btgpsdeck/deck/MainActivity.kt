package app.btgpsdeck.deck

import android.Manifest.permission.BLUETOOTH_CONNECT
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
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
import androidx.compose.runtime.produceState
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
import app.btgpsdeck.core.GpsState
import app.btgpsdeck.core.SignalState
import app.btgpsdeck.deck.link.PhoneChoice
import kotlinx.coroutines.delay

/** Only what the bridge needs to be set up and watched. The real deck screen comes in Phase 3. */
class MainActivity : ComponentActivity() {
    private val choice by lazy { PhoneChoice(this) }
    private var screen by mutableStateOf<Screen>(Screen.Status)

    private val askForBluetooth = registerForActivityResult(RequestPermission()) { connectOrAsk() }

    private sealed interface Screen {
        data object Status : Screen
        data object NeedsPermission : Screen
        class ChoosePhone(val phones: List<BluetoothDevice>) : Screen
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (val shown = screen) {
                    Screen.Status -> Status()
                    Screen.NeedsPermission -> {
                        Label(stringResource(R.string.bluetooth_permission))
                        BigButton(stringResource(R.string.allow)) { askForBluetooth.launch(BLUETOOTH_CONNECT) }
                    }
                    is Screen.ChoosePhone -> ChoosePhone(shown.phones)
                }
            }
        }
    }

    /** Also runs when the user comes back from pairing or from the developer options. */
    override fun onStart() {
        super.onStart()
        connectOrAsk()
    }

    private fun connectOrAsk() {
        screen = when {
            !mayUseBluetooth() -> Screen.NeedsPermission
            // The service's own source, so that a replay counts as chosen.
            DeckLinkService.findSource(this) == null -> Screen.ChoosePhone(pairedPhones())
            else -> {
                DeckLinkService.start(this)
                Screen.Status
            }
        }
    }

    private fun mayUseBluetooth() =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || checkSelfPermission(BLUETOOTH_CONNECT) == PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // Only called when mayUseBluetooth.
    private fun pairedPhones(): List<BluetoothDevice> =
        getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty().sortedBy { it.name }

    @Composable
    private fun Status() {
        val state by DeckLinkService.state.collectAsState()
        if (state.phoneName == null) {
            Label(stringResource(R.string.stopped), size = 48.sp)
            BigButton(stringResource(R.string.connect), ::connectOrAsk)
        } else {
            Bridge(state)
        }
        BigButton(stringResource(R.string.change_phone)) { screen = Screen.ChoosePhone(pairedPhones()) }
        BigButton(stringResource(R.string.share_log), ::shareLog)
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
        if (phones.isEmpty()) Label(stringResource(R.string.no_paired_phone))
        for (phone in phones) {
            val name = phone.name ?: phone.address
            BigButton(name) {
                choice.save(phone.address, name)
                connectOrAsk()
            }
        }
    }

    private fun shareLog() {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, eventLog().read())
        startActivity(Intent.createChooser(send, null))
    }
}

/** The call that wakes the phone fails and the next one connects, so a healthy phone needs well under a minute. */
private const val HINT_AFTER_MS = 60_000L

private val WARNING = Color(0xFFFFB74D)

@Composable
private fun Label(text: String, color: Color = Color.White, size: TextUnit = 20.sp) {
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
