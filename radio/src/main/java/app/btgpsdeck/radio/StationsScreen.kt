package app.btgpsdeck.radio

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.btgpsdeck.core.Maker
import app.btgpsdeck.core.OwnRadio.Trouble
import app.btgpsdeck.core.makerOf

internal sealed interface Results {
    data object None : Results
    data object Searching : Results
    data object Failed : Results
    data class Found(val stations: List<Station>) : Results
}

internal class StationActions(
    val search: (String) -> Unit = {},
    val add: (Station) -> Unit = {},
    val remove: (Station) -> Unit = {},
    /** By that many places, up if it is negative. */
    val move: (Station, Int) -> Unit = { _, _ -> },
    val play: (Station) -> Unit = {},
    val toggle: () -> Unit = {},
    val shareLog: () -> Unit = {},
    /** To the settings where the maker's way of closing apps can be switched off. */
    val openSettings: (Maker) -> Unit = {},
)

/** The same as those of the deck's setup. */
private class Colors(val ground: Color, val ink: Color, val button: Color)

private val DAY = Colors(ground = Color(0xFFE2F4F6), ink = Color(0xFF0A2A33), button = Color.White)
private val NIGHT = Colors(ground = Color(0xFF0A1330), ink = Color(0xFFCFDAF2), button = Color(0xFF1B2C5C))
private val LocalColors = staticCompositionLocalOf { NIGHT }

@Composable
internal fun StationsScreen(favorites: List<Station>, results: Results, heard: Heard, actions: StationActions) {
    val colors = if (isSystemInDarkTheme()) NIGHT else DAY
    CompositionLocalProvider(LocalColors provides colors) {
        Row(
            Modifier.fillMaxSize().background(colors.ground).safeDrawingPadding().padding(horizontal = 24.dp),
            Arrangement.spacedBy(32.dp),
        ) {
            Favorites(favorites, heard, actions, Modifier.weight(1f).fillMaxHeight())
            Search(favorites, results, actions, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun Favorites(stations: List<Station>, heard: Heard, actions: StationActions, modifier: Modifier) {
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Label(stringResource(R.string.favorites), 28.sp, Modifier.padding(top = 24.dp), FontWeight.Bold)
            Label(stringResource(if (stations.isEmpty()) R.string.favorites_empty else R.string.favorites_help))
        }
        item {
            Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                if (stations.isNotEmpty() || heard.isOn) {
                    if (heard.isOn) Sign(R.drawable.ic_pause, stringResource(R.string.pause), actions.toggle)
                    else Sign(R.drawable.ic_play, stringResource(R.string.play), actions.toggle)
                }
                Label(stateOf(heard), modifier = Modifier.weight(1f), weight = FontWeight.Bold)
            }
        }
        itemsIndexed(stations, key = { _, station -> station.id }) { index, station ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                Words(station, Modifier.weight(1f).clickable(role = Role.Button) { actions.play(station) })
                if (index > 0) Sign(R.drawable.ic_up, stringResource(R.string.up, station.name)) { actions.move(station, -1) }
                if (index < stations.lastIndex) {
                    Sign(R.drawable.ic_down, stringResource(R.string.down, station.name)) { actions.move(station, 1) }
                }
                Sign(R.drawable.ic_remove, stringResource(R.string.remove, station.name)) { actions.remove(station) }
            }
        }
        item { KeepAlive(actions.openSettings) }
        item {
            Wide(stringResource(R.string.share_log), Modifier.padding(vertical = 24.dp), actions.shareLog)
        }
    }
}

/** The radio plays without a screen for a whole drive, and tablets like to close such apps. */
@Composable
private fun KeepAlive(openSettings: (Maker) -> Unit) {
    val maker = makerOf(Build.MANUFACTURER, Build.BRAND)
    val help = when (maker) {
        Maker.HUAWEI -> R.string.keep_alive_huawei
        Maker.SAMSUNG -> R.string.keep_alive_samsung
        Maker.XIAOMI -> R.string.keep_alive_xiaomi
        Maker.LENOVO -> R.string.keep_alive_lenovo
        Maker.OTHER -> R.string.keep_alive_other
    }
    Column(Modifier.padding(top = 24.dp), Arrangement.spacedBy(8.dp)) {
        Label(stringResource(R.string.keep_alive_title), 20.sp, weight = FontWeight.Bold)
        Label(stringResource(help))
        Wide(stringResource(if (maker.onAppPage) R.string.open_app_info else R.string.open_settings)) { openSettings(maker) }
    }
}

@Composable
private fun stateOf(heard: Heard): String {
    val name = heard.name.orEmpty()
    return when {
        !heard.isOn -> stringResource(R.string.off)
        heard.isHeard -> stringResource(R.string.on, name)
        heard.trouble == Trouble.NO_NETWORK.name -> stringResource(R.string.no_network)
        heard.trouble == Trouble.STATION.name -> stringResource(R.string.station_silent, name)
        else -> stringResource(R.string.connecting, name)
    }
}

@Composable
private fun Search(favorites: List<Station>, results: Results, actions: StationActions, modifier: Modifier) {
    val colors = LocalColors.current
    val focus = LocalFocusManager.current
    var name by rememberSaveable { mutableStateOf("") }
    fun search() {
        focus.clearFocus()
        actions.search(name)
    }
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Label(stringResource(R.string.search_title), 28.sp, Modifier.padding(top = 24.dp), FontWeight.Bold)
            Label(stringResource(R.string.search_help))
        }
        item {
            val hint = stringResource(R.string.search_hint)
            BasicTextField(
                name, { name = it }, Modifier.fillMaxWidth().padding(top = 8.dp).semantics { contentDescription = hint },
                textStyle = TextStyle(color = colors.ink, fontSize = 20.sp), singleLine = true, cursorBrush = SolidColor(colors.ink),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { search() }),
                decorationBox = { field ->
                    Box(
                        Modifier.heightIn(min = 64.dp).background(colors.button).padding(horizontal = 20.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (name.isEmpty()) Label(hint)
                        field()
                    }
                },
            )
        }
        item { Wide(stringResource(R.string.search), onClick = ::search) }
        when (results) {
            Results.None -> Unit
            Results.Searching -> item { Label(stringResource(R.string.searching)) }
            Results.Failed -> item { Label(stringResource(R.string.search_failed)) }
            is Results.Found -> {
                if (results.stations.isEmpty()) item { Label(stringResource(R.string.search_nothing)) }
                itemsIndexed(results.stations) { _, station ->
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                        Words(station, Modifier.weight(1f))
                        if (favorites.any { it.id == station.id }) {
                            val text = stringResource(R.string.is_added, station.name)
                            Box(Modifier.size(64.dp).semantics { contentDescription = text }, Alignment.Center) { Icon(R.drawable.ic_check) }
                        } else {
                            Sign(R.drawable.ic_add, stringResource(R.string.add, station.name)) { actions.add(station) }
                        }
                    }
                }
            }
        }
        item { Box(Modifier.padding(12.dp)) }
    }
}

@Composable
private fun Words(station: Station, modifier: Modifier) {
    Column(modifier.heightIn(min = 64.dp).padding(vertical = 8.dp), Arrangement.Center) {
        Label(station.name, 20.sp, weight = FontWeight.Bold, maxLines = 2)
        val megabytes = station.megabytesPerHour
        val use = if (megabytes == null) stringResource(R.string.bitrate_unknown)
        else stringResource(R.string.bitrate, station.bitrate, megabytes)
        Label(use, 16.sp)
    }
}

@Composable
private fun Label(
    text: String, size: TextUnit = 18.sp, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Normal,
    maxLines: Int = Int.MAX_VALUE,
) = BasicText(
    text, modifier, TextStyle(color = LocalColors.current.ink, fontSize = size, fontWeight = weight),
    maxLines = maxLines, overflow = TextOverflow.Ellipsis,
)

@Composable
private fun Icon(id: Int) = Image(painterResource(id), null, Modifier.size(32.dp), colorFilter = ColorFilter.tint(LocalColors.current.ink))

@Composable
private fun Sign(icon: Int, text: String, onClick: () -> Unit) = Box(
    Modifier.size(64.dp).background(LocalColors.current.button).clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = text },
    Alignment.Center,
) { Icon(icon) }

@Composable
private fun Wide(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.fillMaxWidth().heightIn(min = 64.dp).background(LocalColors.current.button).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 20.dp, vertical = 12.dp),
    Alignment.CenterStart,
) { Label(text, 20.sp, weight = FontWeight.Bold) }
