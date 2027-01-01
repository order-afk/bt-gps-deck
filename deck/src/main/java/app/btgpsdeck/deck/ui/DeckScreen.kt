package app.btgpsdeck.deck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.Light
import app.btgpsdeck.deck.Place
import app.btgpsdeck.deck.R
import app.btgpsdeck.deck.TabletState
import app.btgpsdeck.deck.music.Music
import app.btgpsdeck.deck.music.Radio
import kotlin.math.roundToInt

@Immutable
internal class DeckActions(
    val openMap: () -> Unit,
    val openPlace: (Place) -> Unit,
    val editPlaces: () -> Unit,
    val connect: () -> Unit,
    val home: () -> Unit,
    val everything: () -> Unit,
    val apps: () -> Unit,
    val setup: () -> Unit,
    val tabletSettings: () -> Unit,
    /** To the music screen. The next four are for the player. */
    val music: () -> Unit,
    val toggleMusic: () -> Unit,
    val nextSong: () -> Unit,
    val previousSong: () -> Unit,
    /** To this many milliseconds from the beginning of the song. */
    val seekSong: (Long) -> Unit,
    val radio: RadioActions = RadioActions(),
)

/** The sky is there to be looked at, the ground to be touched. */
@Composable
internal fun DeckScreen(
    outlook: Outlook, tablet: TabletState, now: Now, places: List<Place>, music: Music, missing: Int, actions: DeckActions,
    /** What was started last, if that is the radio. Otherwise the place belongs to the music. */
    radio: Radio? = null,
) {
    val light = now.sun.light
    val palette = palette(light, outlook.weather)
    DrivingScreen(palette.land.sky) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                val degrees = if (tablet.hot) tablet.temperatureTenths?.let { Math.floorDiv(it, 10) } else null
                // Yellow belongs to the warning, which would also run into the sun.
                val sun = now.sun.takeIf { outlook.weather != Weather.FOG && degrees == null }
                Sky(palette, light, outlook.weather, sun, Modifier.fillMaxSize())
                if (outlook.hasPosition) Driving(outlook, palette) else Explanation(outlook, palette)
                Label(
                    now.clock, palette.ink, 92.sp, Modifier.align(Alignment.TopEnd).padding(top = 28.dp, end = 48.dp),
                    FontWeight.ExtraBold, maxLines = 1, lineHeight = 1.09.em,
                )
                if (degrees != null) {
                    val place = Modifier.align(Alignment.TopEnd).padding(top = 156.dp, end = 48.dp)
                    Plate(stringResource(R.string.tablet_hot, degrees), 36.sp, palette, place)
                }
            }
            Ground(places, music, radio, missing, palette, isStopped = outlook.title == R.string.stopped, actions)
        }
    }
}

@Composable
private fun Driving(outlook: Outlook, palette: Palette) {
    val title = stringResource(outlook.title)
    if (outlook.warning) {
        Plate(title, 36.sp, palette, Modifier.offset(48.dp, 30.dp))
    } else {
        Row(
            Modifier.offset(48.dp, 36.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(Modifier.size(24.dp).background(palette.live, CircleShape))
            Label(title, palette.ink, 36.sp, weight = FontWeight.Bold)
        }
    }
    Row(Modifier.offset(40.dp, 43.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Speed(outlook, palette.ink, 268.sp, FontWeight.ExtraBold, Modifier.alignByBaseline(), lineHeight = 1.em)
        Label(
            stringResource(R.string.speed_unit), palette.ink, 44.sp, Modifier.alignByBaseline(), FontWeight.ExtraBold,
        )
    }
}

/** Without a measured speed there is no number, as a zero would be a claim. */
internal fun speedText(fix: Fix): String = fix.speedMps?.let { "${(it * 3.6f).roundToInt()}" } ?: "--"

/** The one part of a screen that is composed again when the speed changes. */
@Composable
internal fun Speed(
    outlook: Outlook, color: Color, size: TextUnit, weight: FontWeight, modifier: Modifier = Modifier, lineHeight: TextUnit,
) = Label(outlook.speedNow() ?: "--", color, size, modifier, weight, maxLines = 1, lineHeight = lineHeight)

/** Much of its height is empty above and below the digits, and may lie over something else. */
@Composable
private fun Digits(text: String, color: Color, modifier: Modifier = Modifier) =
    Label(text, color, 268.sp, modifier, FontWeight.ExtraBold, maxLines = 1, lineHeight = 1.em)

/** In the fog: what is wrong, and what can be done about it. */
@Composable
private fun Explanation(outlook: Outlook, palette: Palette) {
    // Its width ends where the clock and the plate about the heat begin.
    Column(Modifier.offset(48.dp, 36.dp).width(930.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
        val title = stringResource(outlook.title)
        if (outlook.warning) {
            Plate(title, 68.sp, palette, icon = R.drawable.ic_warning)
        } else {
            Label(title, palette.ink, 68.sp, weight = FontWeight.ExtraBold, lineHeight = 1.12.em)
        }
        outlook.hint?.let {
            Label(stringResource(it), palette.ink, 44.sp, Modifier.widthIn(max = 760.dp), FontWeight.Bold)
        }
    }
}

/** Something is wrong right now. Yellow, like the signs at roadworks. */
@Composable
private fun Plate(text: String, size: TextUnit, palette: Palette, modifier: Modifier = Modifier, icon: Int? = null) {
    Row(
        modifier.background(palette.warning).padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (icon != null) Icon(icon, palette.onWarning, 64.dp)
        Label(
            text, palette.onWarning, size, weight = FontWeight.ExtraBold, maxLines = 1, lineHeight = 1.15.em,
            autoSize = TextAutoSize.StepBased(minFontSize = 32.sp, maxFontSize = size, stepSize = 2.sp),
        )
    }
}

private val PARKING_SUN = Disc(980f, 360f, 84f)

internal val GROUND_HEIGHT = 288.dp

@Composable
private fun Ground(
    places: List<Place>, music: Music, radio: Radio?, missing: Int, palette: Palette, isStopped: Boolean, actions: DeckActions,
) {
    Row(Modifier.fillMaxWidth().height(GROUND_HEIGHT)) {
        val map = Modifier.weight(430f).fillMaxHeight()
        if (isStopped) {
            Main(stringResource(R.string.connect), null, palette, map, actions.connect)
        } else {
            Main(stringResource(R.string.open_map), R.drawable.ic_map, palette, map, actions.openMap)
        }
        val shown = places.take(2)
        for (place in shown) {
            val part = Modifier.weight(400f / shown.size).fillMaxHeight()
            PlaceBlock(place.name, palette.covers[place.color], palette.onGround, part) { actions.openPlace(place) }
        }
        if (shown.isEmpty()) {
            Block(
                stringResource(R.string.add_place), R.drawable.ic_add, palette.covers[0].ground, palette.onGround,
                Modifier.weight(400f).fillMaxHeight(), 44.sp, actions.editPlaces,
            )
        }
        val sound = Modifier.weight(330f).fillMaxHeight()
        if (radio != null) RadioBlock(radio, palette, sound, actions.radio) else MusicBlock(music, palette, sound, actions)
        Everything(missing, palette, Modifier.weight(120f).fillMaxHeight(), actions.everything)
    }
}

@Composable
private fun Main(text: String, icon: Int?, palette: Palette, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.background(palette.go).clickable(role = Role.Button, onClick = onClick).padding(40.dp, 36.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(Modifier.height(72.dp)) { if (icon != null) Icon(icon, palette.onGo, 72.dp) }
        Label(text, palette.onGo, 76.sp, weight = FontWeight.ExtraBold, maxLines = 1, lineHeight = 1.05.em)
    }
}

/** Yellow as long as something is not set up. */
@Composable
private fun Everything(missing: Int, palette: Palette, modifier: Modifier, onClick: () -> Unit) {
    val ink = if (missing > 0) palette.onWarning else palette.onGround
    Column(
        modifier.background(if (missing > 0) palette.warning else palette.all)
            .clickable(role = Role.Button, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(if (missing > 0) R.drawable.ic_warning else R.drawable.ic_grid, ink, 56.dp)
        Label(stringResource(R.string.everything), ink, 30.sp, weight = FontWeight.Bold)
        if (missing > 0) Label(stringResource(R.string.missing_count, missing), ink, 28.sp, weight = FontWeight.Bold)
    }
}

/** The power is gone and the bridge ends soon. One answer, as wide as the screen. */
@Composable
internal fun ParkingScreen(seconds: Int, light: Light, keepOn: () -> Unit) {
    val palette = parkingPalette(light)
    DrivingScreen(palette.land.sky) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                // Not where the sun really is: it goes down for the drive.
                Sky(palette, Light.DAY, Weather.FOG, null, Modifier.fillMaxSize(), PARKING_SUN)
                Countdown(seconds, palette)
            }
            Box(
                Modifier.fillMaxWidth().height(GROUND_HEIGHT).background(palette.go)
                    .clickable(role = Role.Button, onClick = keepOn).padding(horizontal = 48.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Label(stringResource(R.string.keep_on), palette.onGo, 104.sp, weight = FontWeight.ExtraBold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun BoxScope.Countdown(seconds: Int, palette: Palette) {
    Label(
        stringResource(R.string.parking), palette.ink, 52.sp, Modifier.align(Alignment.TopStart).offset(48.dp, 36.dp),
        FontWeight.ExtraBold,
    )
    Row(
        Modifier.offset(40.dp, 51.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        Digits("$seconds", palette.ink)
        Label(
            stringResource(R.string.parking_seconds), palette.ink, 44.sp, Modifier.width(420.dp), FontWeight.ExtraBold,
        )
    }
}
