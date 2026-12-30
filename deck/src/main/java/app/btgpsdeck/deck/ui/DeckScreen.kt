package app.btgpsdeck.deck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.GpsState
import app.btgpsdeck.core.SignalState
import app.btgpsdeck.deck.DeckState
import app.btgpsdeck.deck.Place
import app.btgpsdeck.deck.R
import app.btgpsdeck.deck.SetupItem
import app.btgpsdeck.deck.SinkResult
import app.btgpsdeck.deck.TabletState
import app.btgpsdeck.deck.setup.nameOf
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** The call that wakes the phone fails and the next one connects, so a healthy phone needs well under a minute. */
private const val HINT_AFTER_MS = 60_000L

internal class DeckActions(
    val openMap: () -> Unit,
    val openPlace: (Place) -> Unit,
    val editPlaces: () -> Unit,
    val setup: () -> Unit,
    val connect: () -> Unit,
    val keepOn: () -> Unit,
)

/** What the driver sees: on the left how things stand, on the right where to go. */
@Composable
internal fun DeckScreen(
    state: DeckState, tablet: TabletState, places: List<Place>, missing: Set<SetupItem>, actions: DeckActions,
) {
    Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        Column(Modifier.weight(0.42f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val parking = tablet.parkSeconds != null
            if (parking) Headline(stringResource(R.string.parking)) else Status(state)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                // Room for three digits. Follows the space and not the font setting, as they are large enough.
                Instrument(state, tablet, actions, digits = minOf(maxWidth / 2f, maxHeight * 0.55f))
            }
            if (!parking) Devices(state, tablet)
        }
        Column(Modifier.weight(0.58f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Signs(places, actions)
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val half = Modifier.weight(1f).fillMaxHeight()
                BigButton(stringResource(R.string.edit_places), modifier = half, onClick = actions.editPlaces)
                SetupButton(missing, half, actions.setup)
            }
        }
    }
}

@Composable
private fun Status(state: DeckState) {
    val colors = LocalDeckColors.current
    val text = stringResource(
        when {
            state.phoneName == null -> R.string.stopped
            state.bluetoothOff -> R.string.bluetooth_off
            else -> when (state.signal) {
                SignalState.NO_LINK -> R.string.signal_no_link
                SignalState.WAITING -> R.string.signal_waiting
                SignalState.LIVE -> R.string.signal_live
                SignalState.WARNING -> R.string.signal_warning
                SignalState.LOST -> R.string.signal_lost
            }
        },
    )
    val trouble = state.signal == SignalState.WARNING || state.signal == SignalState.LOST || state.bluetoothOff
    if (trouble) {
        WarningPlate(text, 26.sp)
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val live = state.signal == SignalState.LIVE
            Box(Modifier.size(18.dp).background(if (live) colors.live else colors.quiet, CircleShape))
            Headline(text)
        }
    }
}

@Composable
private fun Headline(text: String) = Label(text, size = 26.sp, weight = FontWeight.Bold)

/** One thing at a time, the most urgent first. */
@Composable
private fun Instrument(state: DeckState, tablet: TabletState, actions: DeckActions, digits: Dp) {
    val help = help(state)
    val fix = state.lastFix
    // Scrolls only when the largest font meets the longest text.
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            tablet.parkSeconds != null -> Parking(tablet.parkSeconds, digits * 0.75f, actions.keepOn)
            state.phoneName == null -> BigButton(stringResource(R.string.connect), onClick = actions.connect)
            help != null -> Label(stringResource(help), size = 22.sp)
            fix != null -> Speed(fix, digits)
        }
    }
}

@Composable
private fun Parking(seconds: Int, digits: Dp, keepOn: () -> Unit) {
    val colors = LocalDeckColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Digits("$seconds", digits, Modifier.alignByBaseline())
        Label(stringResource(R.string.parking_seconds), size = 22.sp, modifier = Modifier.weight(1f).alignByBaseline())
    }
    BigButton(stringResource(R.string.keep_on), colors.onWarningSign, ground = colors.warningSign, onClick = keepOn)
}

@Composable
private fun Speed(fix: Fix, digits: Dp) {
    Column {
        Digits(speedText(fix), digits)
        Label(stringResource(R.string.speed_unit), LocalDeckColors.current.quiet, 26.sp)
    }
}

/** Without a measured speed there is no number, as a zero would be a claim. */
internal fun speedText(fix: Fix): String = fix.speedMps?.let { "${(it * 3.6f).roundToInt()}" } ?: "--"

@Composable
private fun Digits(text: String, height: Dp, modifier: Modifier = Modifier) {
    val size = with(LocalDensity.current) { height.toSp() }
    Label(text, size = size, modifier = modifier, weight = FontWeight.Bold, maxLines = 1, lineHeight = 1.em)
}

/** What the driver can do about it. Null: nothing, or nothing yet. */
@Composable
private fun help(state: DeckState): Int? {
    val searching = state.phoneName != null && state.signal == SignalState.NO_LINK && !state.bluetoothOff
    val silent by produceState(false, searching) {
        value = false
        if (searching) {
            delay(HINT_AFTER_MS)
            value = true
        }
    }
    return when {
        state.bluetoothOff -> R.string.bluetooth_off_hint
        state.sink == SinkResult.NOT_ALLOWED -> R.string.mock_not_allowed
        state.sink == SinkResult.LOCATION_OFF -> R.string.location_off
        state.phoneGps == GpsState.DISABLED -> R.string.gps_disabled
        state.phoneGps == GpsState.NO_PERMISSION -> R.string.gps_no_permission
        silent -> R.string.phone_silent
        else -> null
    }
}

@Composable
private fun Devices(state: DeckState, tablet: TabletState) {
    val quiet = LocalDeckColors.current.quiet
    state.phoneName?.let { Label(it, quiet, maxLines = 1) }
    val degrees = tablet.temperatureTenths?.let { Math.floorDiv(it, 10) } ?: return
    if (tablet.hot) {
        WarningPlate(stringResource(R.string.tablet_hot, degrees))
    } else {
        Label(stringResource(R.string.tablet_temperature, degrees), quiet, maxLines = 1)
    }
}

@Composable
private fun ColumnScope.Signs(places: List<Place>, actions: DeckActions) {
    val colors = LocalDeckColors.current
    // The map takes what the places leave. More than two rows of places share the space with it and scroll.
    val many = places.size > 4
    RoadSign(
        stringResource(R.string.open_map), colors.mapSign, 40.sp, Modifier.fillMaxWidth().weight(1f), actions.openMap,
    )
    if (places.isEmpty()) return
    Column(
        if (many) Modifier.weight(2f).verticalScroll(rememberScrollState()) else Modifier,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        for (pair in places.chunked(2)) {
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val half = Modifier.weight(1f).fillMaxHeight().heightIn(min = 88.dp)
                for (place in pair) RoadSign(place.name, colors.placeSign, 26.sp, half) { actions.openPlace(place) }
            }
        }
    }
}

@Composable
private fun SetupButton(missing: Set<SetupItem>, modifier: Modifier, onClick: () -> Unit) {
    if (missing.isEmpty()) {
        BigButton(stringResource(R.string.setup), modifier = modifier, onClick = onClick)
        return
    }
    val colors = LocalDeckColors.current
    val context = LocalContext.current
    val text = missing.singleOrNull()?.let { stringResource(R.string.setup_missing_one, nameOf(it, context)) }
        ?: stringResource(R.string.setup_missing_many, missing.size)
    BigButton(text, colors.onWarningSign, modifier, colors.warningSign, onClick)
}
