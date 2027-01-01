package app.btgpsdeck.deck.ui

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.btgpsdeck.core.Light
import app.btgpsdeck.core.cover.CoverSeed
import app.btgpsdeck.core.cover.MusicColors
import app.btgpsdeck.core.cover.musicColors
import app.btgpsdeck.deck.R
import app.btgpsdeck.deck.music.Music
import app.btgpsdeck.deck.music.Progress
import app.btgpsdeck.deck.music.Song
import kotlinx.coroutines.delay

/** What the two tall bars show and change, from 0 to 1. Without a [brightness] its bar is not there. */
@Immutable
internal class Bars(
    val volume: Float, val brightness: Float?, val changeVolume: (Float) -> Unit, val changeBrightness: (Float) -> Unit,
)

@Composable
private fun titleOf(music: Music): String = music.song?.title ?: music.player ?: stringResource(R.string.music)

/** What there is to say besides the title. */
@Composable
private fun lineOf(music: Music): String? = when {
    music.starting -> stringResource(R.string.music_starting)
    music.song != null -> music.song.artist ?: music.player
    else -> null
}

/** On the home screen: what plays, and the two buttons that are needed most. The words lead to the music screen. */
@Composable
internal fun MusicBlock(music: Music, palette: Palette, modifier: Modifier, actions: DeckActions) {
    Column(modifier.background(palette.music)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().clickable(role = Role.Button, onClick = actions.music)
                .padding(start = 28.dp, top = 28.dp, end = 20.dp),
        ) {
            Label(titleOf(music), palette.onGround, 40.sp, weight = FontWeight.ExtraBold, maxLines = 1, lineHeight = 1.15.em)
            lineOf(music)?.let { Label(it, palette.soft, 28.sp, maxLines = 1) }
        }
        Row(Modifier.padding(start = 28.dp, bottom = 26.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            RoundButton(stringResource(knobOf(music).text), knobOf(music).icon, palette.music, palette.play, actions.toggleMusic)
            RoundButton(stringResource(R.string.next_song), R.drawable.ic_next, palette.onGround, Color.Transparent, actions.nextSong)
        }
    }
}

/** What the one large button does next. */
internal enum class Knob(val text: Int, val icon: Int) {
    PLAY(R.string.play, R.drawable.ic_play),
    PAUSE(R.string.pause, R.drawable.ic_pause),

    /** Nobody can tell whether it plays, so the button does not say so either. */
    EITHER(R.string.play_or_pause, R.drawable.ic_play_pause),
    OPEN(R.string.open_app, R.drawable.ic_open),
}

/** Already the other one while the player starts, so that the tap is seen. */
internal fun knobOf(music: Music) = if (music.playing || music.starting) Knob.PAUSE else Knob.PLAY

@Composable
internal fun RoundButton(name: String, icon: Int, ink: Color, ground: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(120.dp).clip(CircleShape).background(ground).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, ink, 56.dp)
    }
}

/** Drawn when a song has no cover, and the color of the screen as well. */
private val WITHOUT_COVER = CoverSeed.ofColor(0xFF5A2EA6.toInt())

/** The whole screen takes the color of the cover, as in Prosona. */
@Composable
internal fun MusicScreen(music: Music, bars: Bars, outlook: Outlook, light: Light, actions: DeckActions) {
    val seed = music.song?.seed ?: WITHOUT_COVER
    val colors = remember(seed, light) { musicColors(seed, dark = light != Light.DAY) }
    DrivingScreen(Color(colors.flood)) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().weight(1f).padding(start = 48.dp, top = 44.dp, end = 34.dp, bottom = 44.dp)) {
                Picture(music.song, colors, light)
                Playing(music, colors, Modifier.weight(1f).padding(start = 48.dp, end = 20.dp), actions.seekSong)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (bars.brightness != null) {
                        LevelBar(R.string.brightness, R.drawable.ic_brightness, bars.brightness, colors, bars.changeBrightness)
                    }
                    LevelBar(R.string.volume, R.drawable.ic_volume, bars.volume, colors, bars.changeVolume)
                }
            }
            Buttons(music, colors, outlook, light, actions)
        }
    }
}

/** The cover, or else a drawn one with the first letter of the song. */
@Composable
private fun Picture(song: Song?, colors: MusicColors, light: Light) = BoxWithConstraints(Modifier.fillMaxHeight()) {
    val room = maxHeight
    val cover = song?.cover
    if (cover != null) {
        val ratio = cover.width.toFloat() / cover.height
        // Most are square. A wide one, like that of a video, is cut at its sides.
        val width = minOf(room * ratio, room * 0.9f, 440.dp) // On 4:3 the height is no limit, but the title needs its part.
        val shade = if (light == Light.NIGHT) 0.45f else 0f
        Image(
            cover, contentDescription = null,
            Modifier.width(width).height(minOf(width / ratio, room)).drawWithContent {
                drawContent()
                // A white cover would be the brightest thing in the car.
                drawRect(Color.Black, alpha = shade)
            },
            contentScale = ContentScale.Crop,
        )
        return@BoxWithConstraints
    }
    val letter = song?.title?.let(::coverLetter)
    val ink = Color(if (light == Light.DAY) colors.onPlay else colors.bar)
    val measurer = rememberTextMeasurer()
    val result = remember(letter, measurer) {
        letter?.let { measurer.measure(it, textStyle(420.sp, FontWeight.ExtraBold, lineHeight = 1.em)) }
    }
    Box(
        Modifier.width(300.dp).height(room).background(Color(colors.play)).clipToBounds().drawBehind {
            // Cut off at the bottom, like the letters of the places.
            if (result != null) drawText(result, ink, Offset(20.dp.toPx(), size.height + 32.dp.toPx() - result.firstBaseline))
        },
        contentAlignment = Alignment.Center,
    ) {
        if (letter == null) Icon(R.drawable.ic_music, ink, 180.dp)
    }
}

private val TITLE_SIZES = listOf(104, 92, 80, 68, 60, 52, 44)

@Composable
private fun Playing(music: Music, colors: MusicColors, modifier: Modifier, seek: (Long) -> Unit) {
    val title = titleOf(music)
    val ink = Color(colors.onFlood)
    val soft = Color(colors.soft)
    Column(modifier.fillMaxHeight(), verticalArrangement = Arrangement.Bottom) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
            val room = Constraints(maxWidth = constraints.maxWidth, maxHeight = constraints.maxHeight)
            val (size) = rememberFitting(title, TITLE_SIZES, 1.06.em, room)
            Label(title, ink, size.sp, weight = FontWeight.ExtraBold, maxLines = 3, lineHeight = 1.06.em)
        }
        val line = lineOf(music) ?: if (music.hasAccess) null else stringResource(R.string.music_name_hint)
        if (line != null) Label(line, soft, 40.sp, Modifier.padding(top = 10.dp), FontWeight.Bold, maxLines = 1)
        val duration = music.song?.durationMs
        val progress = music.progress
        if (duration != null && progress != null) SongBar(music, duration, progress, colors, seek)
    }
}

/** A player that does not answer to a move gets this long, then the bar tells again where the song is. */
private const val MOVE_WITHIN_MS = 2000L

/** The finger may be anywhere on the bar or its time. The song moves when it is lifted, not on the way there. */
@Composable
private fun SongBar(music: Music, duration: Long, progress: Progress, colors: MusicColors, seek: (Long) -> Unit) {
    // The clock is read only where it is drawn, so the second that passes does not compose the bar again. Behind
    // another app nobody sees it: it stops with the lifecycle and takes the time anew when the deck is back.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now = produceState(SystemClock.elapsedRealtime(), progress, music.playing, lifecycle) {
        value = SystemClock.elapsedRealtime()
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            value = SystemClock.elapsedRealtime()
            while (music.playing) {
                delay(1000)
                value = SystemClock.elapsedRealtime()
            }
        }
    }
    // The next song, or a player that no longer allows it, ends a touch without moving anything.
    val song = listOf(music.player, music.song?.title, music.song?.artist, duration, music.canSeek)
    var wanted by remember(song) { mutableStateOf<Long?>(null) }
    var movedFrom by remember(song) { mutableStateOf<Progress?>(null) }
    val latest by rememberUpdatedState(progress)
    val move by rememberUpdatedState { to: Long ->
        wanted = to
        movedFrom = latest
        seek(to)
    }
    LaunchedEffect(movedFrom) {
        if (movedFrom == null) return@LaunchedEffect
        delay(MOVE_WITHIN_MS)
        wanted = null
        movedFrom = null
    }
    // Until the player tells its new place, so that the bar does not jump back.
    val position = { wanted.takeIf { movedFrom == null || movedFrom == progress } ?: progress.at(now.value).coerceIn(0, duration) }
    val name = stringResource(R.string.song_position)
    val touch = if (!music.canSeek) Modifier else Modifier
        .semantics {
            contentDescription = name
            progressBarRangeInfo = ProgressBarRangeInfo(position().toFloat(), 0f..duration.toFloat())
            setProgress {
                move(it.toLong().coerceIn(0, duration))
                true
            }
        }
        .pointerInput(song) {
            fun placeAt(x: Float) = (duration * (x / size.width).coerceIn(0f, 1f).toDouble()).toLong()
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                movedFrom = null
                var to = placeAt(down.position.x)
                wanted = to
                val lifted = drag(down.id) {
                    it.consume()
                    to = placeAt(it.position.x)
                    wanted = to
                }
                if (lifted) move(to) else wanted = null
            }
        }
    Column(touch.fillMaxWidth().height(120.dp), verticalArrangement = Arrangement.Bottom) {
        Spacer(
            Modifier.fillMaxWidth().height(44.dp).drawBehind {
                val bar = Size(size.width, 16.dp.toPx())
                val top = (size.height - bar.height) / 2
                val x = size.width * position() / duration
                drawRect(Color(colors.track), Offset(0f, top), bar)
                drawRect(Color(colors.bar), Offset(0f, top), bar.copy(width = x))
                if (music.canSeek) {
                    val grip = Size(16.dp.toPx(), size.height)
                    drawRect(Color(colors.bar), Offset((x - grip.width / 2).coerceIn(0f, size.width - grip.width), 0f), grip)
                }
            },
        )
        Elapsed(position, duration, Color(colors.soft))
    }
}

/** The one part of the song bar that is composed again every second. */
@Composable
private fun Elapsed(position: () -> Long, duration: Long, color: Color) {
    Label("${timeText(position())} / ${timeText(duration)}", color, 32.sp, weight = FontWeight.Bold)
}

/** Written like the clock: 1.12, or 1.02.45 for the long ones. */
internal fun timeText(ms: Long): String {
    val seconds = ms / 1000
    val rest = "${seconds / 60 % 60}.${"${seconds % 60}".padStart(2, '0')}"
    return if (seconds < 3600) rest else "${seconds / 3600}.${rest.padStart(5, '0')}"
}

/** The whole bar is the thumb: the press itself sets the level, and the finger may then move. */
@Composable
private fun LevelBar(name: Int, icon: Int, level: Float, colors: MusicColors, onChange: (Float) -> Unit) {
    val text = stringResource(name)
    val change by rememberUpdatedState(onChange)
    Column(
        // Wider than what is drawn, so that it is hit without aiming.
        Modifier.width(120.dp).fillMaxHeight()
            .semantics {
                contentDescription = text
                progressBarRangeInfo = ProgressBarRangeInfo(level, 0f..1f)
                setProgress {
                    change(it)
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val bar = size.height - BELOW_BAR.toPx()
                    val down = awaitFirstDown()
                    down.consume()
                    change((1 - down.position.y / bar).coerceIn(0f, 1f))
                    drag(down.id) {
                        it.consume()
                        change((1 - it.position.y / bar).coerceIn(0f, 1f))
                    }
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(
            Modifier.width(92.dp).weight(1f).clip(RoundedCornerShape(20.dp)).drawBehind {
                drawRect(Color(colors.track))
                val filled = size.height * level
                drawRect(Color(colors.bar), Offset(0f, size.height - filled), Size(size.width, filled))
            },
        )
        Icon(icon, Color(colors.onFlood), 52.dp, Modifier.padding(top = BELOW_BAR - 52.dp))
    }
}

/** For the sign of a bar. */
private val BELOW_BAR = 72.dp

@Composable
private fun Buttons(music: Music, colors: MusicColors, outlook: Outlook, light: Light, actions: DeckActions) {
    val palette = palette(light)
    val ink = Color(colors.onFlood)
    val side = Color(colors.side)
    Row(Modifier.fillMaxWidth().height(GROUND_HEIGHT)) {
        // No message comes while the deck is in front, so this is where the driver sees that something is wrong.
        if (outlook.warning) {
            Big(stringResource(outlook.title), R.drawable.ic_warning, palette.onWarning, palette.warning, 240f, onClick = actions.home)
        } else {
            Big(stringResource(R.string.go_home), R.drawable.ic_horizon, palette.onGo, palette.go, 240f, onClick = actions.home)
        }
        Big(stringResource(R.string.previous_song), R.drawable.ic_previous, ink, side, 260f, onClick = actions.previousSong)
        Big(stringResource(knobOf(music).text), knobOf(music).icon, Color(colors.onPlay), Color(colors.play), 520f, 104.dp, actions.toggleMusic)
        Big(stringResource(R.string.next_song), R.drawable.ic_next, ink, side, 260f, onClick = actions.nextSong)
    }
}

@Composable
internal fun RowScope.Big(
    text: String, icon: Int, ink: Color, ground: Color, width: Float, size: Dp = 84.dp, onClick: () -> Unit,
) {
    Column(
        Modifier.weight(width).fillMaxHeight().background(ground).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, ink, size)
        Label(text, ink, 40.sp, weight = FontWeight.ExtraBold, lineHeight = 1.15.em, align = TextAlign.Center)
    }
}
