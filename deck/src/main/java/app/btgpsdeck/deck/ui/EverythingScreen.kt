package app.btgpsdeck.deck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.btgpsdeck.core.Light
import app.btgpsdeck.deck.Place
import app.btgpsdeck.deck.R
import app.btgpsdeck.deck.SetupItem
import app.btgpsdeck.deck.setup.nameOf

/** Every place, and the ways to everything else. */
@Composable
internal fun EverythingScreen(
    outlook: Outlook, light: Light, places: List<Place>, missing: Set<SetupItem>, hasRadio: Boolean, actions: DeckActions,
) {
    // The weather is only in the side column. The colors in here are the ones by which the places are known.
    val palette = palette(light)
    DrivingScreen(palette.all) {
        Row(Modifier.fillMaxSize()) {
            SideColumn(outlook, light, actions.home)
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                val tiles = places.map<Place, @Composable (Modifier) -> Unit> { place ->
                    { PlaceBlock(place.name, palette.covers[place.color], palette.onGround, it) { actions.openPlace(place) } }
                } + listOfNotNull<@Composable (Modifier) -> Unit>(
                    {
                        // The way to remove one is there too, once there is something to remove.
                        val text = if (places.isEmpty()) R.string.add_place else R.string.edit_places
                        Tile(stringResource(text), R.drawable.ic_add, palette.block(ADD_TILE), palette, it, actions.editPlaces)
                    },
                    {
                        Tile(stringResource(R.string.music), R.drawable.ic_music, palette.block(MUSIC_TILE), palette, it, actions.music)
                    },
                    if (!hasRadio) null else { it ->
                        Tile(stringResource(R.string.radio), R.drawable.ic_radio, palette.block(RADIO_TILE), palette, it, actions.radio.show)
                    },
                    {
                        Tile(stringResource(R.string.apps), R.drawable.ic_grid, palette.block(APPS_TILE), palette, it, actions.apps)
                    },
                    { SetupTile(missing, palette, it, actions.setup) },
                    {
                        val text = stringResource(R.string.tablet_settings)
                        Tile(text, R.drawable.ic_sliders, palette.block(SETTINGS_TILE), palette, it, actions.tabletSettings)
                    },
                )
                val columns = if (tiles.size <= 6) 3 else 4
                val rows = tiles.chunked(columns)
                // Two rows fill the screen. Of more, half a row is left at the edge, as a sign that it scrolls.
                val height = with(LocalDensity.current) {
                    (if (rows.size <= 2) constraints.maxHeight / 2 else constraints.maxHeight * 2 / 5).toDp()
                }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    for (row in rows) Row(Modifier.fillMaxWidth().height(height)) {
                        for (tile in row) tile(Modifier.weight(1f).fillMaxHeight())
                        if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
                    }
                }
            }
        }
    }
}

@Composable
private fun Tile(
    text: String, icon: Int, ground: Color, palette: Palette, modifier: Modifier,
    onClick: () -> Unit,
) = Block(text, icon, ground, palette.onGround, modifier, onClick = onClick)

@Composable
private fun SetupTile(missing: Set<SetupItem>, palette: Palette, modifier: Modifier, onClick: () -> Unit) {
    if (missing.isEmpty()) {
        Tile(stringResource(R.string.setup), R.drawable.ic_check, palette.block(SETUP_TILE), palette, modifier, onClick)
        return
    }
    val context = LocalContext.current
    val text = missing.singleOrNull()?.let { stringResource(R.string.setup_missing_one, nameOf(it, context)) }
        ?: stringResource(R.string.setup_missing_many, missing.size)
    Block(text, R.drawable.ic_warning, palette.warning, palette.onWarning, modifier, onClick = onClick)
}

/** On every page behind the home screen: the way back, and below it how things stand. */
@Composable
internal fun SideColumn(outlook: Outlook, light: Light, home: () -> Unit) {
    val palette = palette(light, outlook.weather)
    Column(Modifier.width(240.dp).fillMaxHeight()) {
        val half = Modifier.weight(1f).fillMaxWidth()
        Block(stringResource(R.string.go_home), R.drawable.ic_horizon, palette.go, palette.onGo, half, 50.sp, home)
        Column(
            half.background(palette.land.sky).padding(horizontal = 26.dp, vertical = 30.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            if (outlook.warning) {
                val plate = Modifier.offset((-10).dp).background(palette.warning).padding(10.dp)
                Label(stringResource(outlook.title), palette.onWarning, 30.sp, plate, FontWeight.ExtraBold, lineHeight = 1.15.em)
            } else if (outlook.fix == null) {
                Label(stringResource(outlook.title), palette.ink, 34.sp, weight = FontWeight.Bold)
            }
            if (outlook.fix != null) {
                Label(speedText(outlook.fix), palette.ink, 108.sp, weight = FontWeight.ExtraBold, maxLines = 1)
                Label(stringResource(R.string.speed_unit), palette.ink, 34.sp, weight = FontWeight.Bold)
            }
        }
    }
}
