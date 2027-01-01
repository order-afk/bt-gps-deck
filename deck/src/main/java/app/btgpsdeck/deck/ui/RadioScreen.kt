package app.btgpsdeck.deck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.btgpsdeck.core.Light
import app.btgpsdeck.core.OwnRadio.Trouble
import app.btgpsdeck.deck.R
import app.btgpsdeck.deck.music.Radio
import app.btgpsdeck.deck.music.Reach
import app.btgpsdeck.deck.music.Station

@Immutable
internal class RadioActions(
    /** To the radio screen. */
    val show: () -> Unit = {},
    val toggle: () -> Unit = {},
    val play: () -> Unit = {},
    val pause: () -> Unit = {},
    val next: () -> Unit = {},
    val previous: () -> Unit = {},
    val tune: (Station) -> Unit = {},
    /** Opens the app itself. */
    val open: () -> Unit = {},
)

internal fun knobOf(radio: Radio): Knob = when {
    radio.reach == Reach.OPEN -> Knob.OPEN
    radio.playing == true || radio.starting -> Knob.PAUSE
    radio.playing == false -> Knob.PLAY
    else -> Knob.EITHER
}

/** In the place of the music while the radio was started last. The words lead to the radio screen. */
@Composable
internal fun RadioBlock(radio: Radio, palette: Palette, modifier: Modifier, actions: RadioActions) {
    Column(modifier.background(palette.music)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().clickable(role = Role.Button, onClick = actions.show)
                .padding(start = 28.dp, top = 28.dp, end = 20.dp),
        ) {
            val line = when {
                radio.starting -> stringResource(R.string.music_starting)
                radio.trouble == Trouble.NO_NETWORK -> stringResource(R.string.radio_no_network_short)
                radio.trouble == Trouble.STATION -> stringResource(R.string.radio_station_silent_short)
                radio.title != null -> radio.name
                else -> stringResource(R.string.radio)
            }
            Label(radio.title ?: radio.name, palette.onGround, 40.sp, weight = FontWeight.ExtraBold, maxLines = 1, lineHeight = 1.15.em)
            Label(line, palette.soft, 28.sp, maxLines = 1)
        }
        Row(Modifier.padding(start = 28.dp, bottom = 26.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            val knob = knobOf(radio)
            RoundButton(stringResource(knob.text), knob.icon, palette.music, palette.play, actions.toggle)
            if (knob != Knob.OPEN) {
                RoundButton(stringResource(R.string.next_song), R.drawable.ic_next, palette.onGround, Color.Transparent, actions.next)
            }
        }
    }
}

/** The ground and the ink of what is on, or turns it on. These areas are large, and at night the white of the day would shine. */
@Immutable
private class Lit(val ground: Color, val ink: Color)

private fun lit(palette: Palette, light: Light) =
    if (light == Light.DAY) Lit(palette.play, palette.music) else Lit(palette.go, palette.onGo)

/** What the chosen app lets others do, and never more: its stations, or only the keys, or nothing but to open it. */
@Composable
internal fun RadioScreen(radio: Radio, outlook: Outlook, light: Light, actions: DeckActions) {
    val palette = palette(light)
    val lit = lit(palette, light)
    DrivingScreen(palette.all) {
        Row(Modifier.fillMaxSize()) {
            SideColumn(outlook, light, actions.home)
            Column(Modifier.weight(1f).fillMaxHeight()) {
                val rest = Modifier.weight(1f).fillMaxWidth()
                if (radio.reach == Reach.STATIONS) Stations(radio, palette, lit, rest, actions.radio.tune) else Words(radio, palette, rest)
                val problem = problemOf(radio)
                if (problem != null) {
                    val place = Modifier.padding(horizontal = 32.dp, vertical = 16.dp)
                    Label(problem, palette.onGround, 32.sp, place, FontWeight.Bold, maxLines = 3)
                }
                Keys(radio, palette, lit, actions.radio)
            }
        }
    }
}

/** Null: none that the driver has to know about. */
@Composable
private fun problemOf(radio: Radio): String? = when {
    radio.refused != null -> {
        val text = when {
            radio.isOwn -> R.string.radio_refused_own
            radio.hasAccess -> R.string.radio_refused_with_access
            else -> R.string.radio_refused
        }
        stringResource(text, radio.refused.name)
    }
    radio.trouble == Trouble.NO_NETWORK -> stringResource(R.string.radio_no_network)
    radio.trouble == Trouble.STATION -> stringResource(R.string.radio_station_silent)
    else -> null
}

/** Covers, like the places. The one that plays looks like the button that plays it. */
@Composable
private fun Stations(
    radio: Radio, palette: Palette, lit: Lit, modifier: Modifier, tune: (Station) -> Unit,
) = BoxWithConstraints(modifier) {
    val columns = if (radio.stations.size <= 6) 3 else 4
    // Two rows fill the space. Of more, half a row is left at the edge, as a sign that it scrolls.
    val height = with(LocalDensity.current) {
        (if (radio.stations.size <= 2 * columns) constraints.maxHeight / 2 else constraints.maxHeight * 2 / 5).toDp()
    }
    LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxSize()) {
        itemsIndexed(radio.stations, key = { _, station -> station.id }) { index, station ->
            val isOn = station.id == radio.station
            val cover = if (isOn) Cover(lit.ground, lit.ink.copy(alpha = 0.25f)) else palette.covers[index % palette.covers.size]
            val ink = if (isOn) lit.ink else palette.onGround
            PlaceBlock(station.name, cover, ink, Modifier.fillMaxWidth().height(height).semantics { selected = isOn }) { tune(station) }
        }
    }
}

@Composable
private fun Words(radio: Radio, palette: Palette, modifier: Modifier) {
    Column(modifier.padding(horizontal = 48.dp, vertical = 40.dp), Arrangement.spacedBy(20.dp, Alignment.Bottom)) {
        Label(radio.title ?: radio.name, palette.onGround, 80.sp, weight = FontWeight.ExtraBold, maxLines = 2, lineHeight = 1.1.em)
        val line = when {
            radio.starting -> stringResource(R.string.music_starting)
            radio.asking -> stringResource(R.string.radio_asking)
            radio.reach == Reach.OPEN -> stringResource(R.string.radio_only_open)
            radio.playing == null -> stringResource(R.string.radio_untold)
            radio.title != null -> radio.name
            else -> null
        }
        if (line != null) Label(line, palette.onGround, 40.sp, weight = FontWeight.Bold)
    }
}

@Composable
private fun Keys(radio: Radio, palette: Palette, lit: Lit, actions: RadioActions) {
    Row(Modifier.fillMaxWidth().height(if (radio.reach == Reach.STATIONS) 200.dp else GROUND_HEIGHT)) {
        val side = palette.block(SETTINGS_TILE)
        if (radio.reach == Reach.OPEN) {
            Big(stringResource(R.string.open_named_app, radio.name), R.drawable.ic_open, lit.ink, lit.ground, 1f, onClick = actions.open)
            return@Row
        }
        Big(stringResource(R.string.previous_song), R.drawable.ic_previous, palette.onGround, side, 160f, 72.dp, actions.previous)
        val knob = knobOf(radio)
        if (knob == Knob.EITHER) {
            // Both, as it is not known which of them is of use now.
            Big(stringResource(R.string.play), R.drawable.ic_play, lit.ink, lit.ground, 220f, 72.dp, actions.play)
            Big(stringResource(R.string.pause), R.drawable.ic_pause, palette.onGround, palette.music, 220f, 72.dp, actions.pause)
        } else {
            Big(stringResource(knob.text), knob.icon, lit.ink, lit.ground, 440f, 72.dp, actions.toggle)
        }
        Big(stringResource(R.string.next_song), R.drawable.ic_next, palette.onGround, side, 160f, 72.dp, actions.next)
        Big(stringResource(R.string.open_app), R.drawable.ic_open, palette.onGround, palette.block(APPS_TILE), 280f, 72.dp, actions.open)
    }
}
