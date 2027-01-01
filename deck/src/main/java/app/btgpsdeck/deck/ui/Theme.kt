package app.btgpsdeck.deck.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleStartEffect
import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.Sun
import app.btgpsdeck.core.sunAt
import app.btgpsdeck.deck.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalTextApi::class)
private fun hanken(weight: FontWeight) = Font(
    R.font.hanken_grotesk_variable, weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

/** The typeface of Prosona. All its digits have the same width, so the speed does not jump sideways. */
internal val HANKEN = FontFamily(hanken(FontWeight.SemiBold), hanken(FontWeight.Bold), hanken(FontWeight.ExtraBold))

/** For the setup and the form for places. The screens for driving have a [Palette]. */
internal class DeckColors(
    val dark: Boolean,
    val ground: Color,
    val ink: Color,
    /** For words about a problem. */
    val alert: Color,
    val button: Color,
)

internal val DAY = DeckColors(
    dark = false,
    ground = Color(0xFFE2F4F6),
    ink = Color(0xFF0A2A33),
    alert = Color(0xFF7A3500),
    button = Color.White,
)

internal val NIGHT = DeckColors(
    dark = true,
    ground = Color(0xFF0A1330),
    ink = Color(0xFFCFDAF2),
    alert = Color(0xFFFFC65C),
    button = Color(0xFF1B2C5C),
)

internal val LocalDeckColors = staticCompositionLocalOf { NIGHT }

/**
 * For everything that is used while driving. In here `1.dp` and `1.sp` are one 800th of the screen's height, whatever
 * the density and the font size of the tablet: on an 8 inch screen about 0.13 mm.
 */
@Composable
internal fun DrivingScreen(ground: Color, content: @Composable BoxScope.() -> Unit) {
    // Nothing is behind Android's bars, should the tablet keep them on the screen.
    BoxWithConstraints(Modifier.fillMaxSize().background(ground).safeDrawingPadding()) {
        val unit = minOf(constraints.maxWidth / 1280f, constraints.maxHeight / 800f).coerceAtLeast(0.01f)
        CompositionLocalProvider(LocalDensity provides Density(unit, fontScale = 1f)) {
            Box(Modifier.fillMaxSize(), content = content)
        }
    }
}

/** What the clock shows and where the sun is. */
internal data class Now(val clock: String, val sun: Sun)

private val CLOCK = DateTimeFormatter.ofPattern("HH.mm", Locale.ROOT)

/**
 * Follows the clock of the tablet. The sun is the one where the car is, so nobody has to switch between day and night.
 * Until the first position the area of the last drive counts, and before the very first drive the tablet's own setting.
 */
@Composable
internal fun rememberNow(here: Fix?): Now = rememberNow(here?.let(::areaOf))

/** Whole degrees. That is exact to a few minutes of sunset, and says no more than the region. */
internal data class Area(val latitude: Int, val longitude: Int)

internal fun areaOf(fix: Fix) = Area(fix.latitude.roundToInt(), fix.longitude.roundToInt())

/** Like the one for a position, for a caller that does not want to be composed again with every position. */
@Composable
internal fun rememberNow(present: Area?): Now {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    var utcMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Only while the screen can be seen. Behind another app nobody looks at the clock, and it is read anew at the start.
    LifecycleStartEffect(Unit) {
        utcMs = System.currentTimeMillis()
        // Unlike a timer, this also comes at once when the tablet wakes up.
        val onTime = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                utcMs = System.currentTimeMillis()
            }
        }
        val changes = IntentFilter(Intent.ACTION_TIME_TICK).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        context.registerReceiver(onTime, changes)
        onStopOrDispose { context.unregisterReceiver(onTime) }
    }
    val area = remember { LastArea(context) }
    LaunchedEffect(present) { if (present != null) area.save(present.latitude to present.longitude) }
    return remember(utcMs, present, dark) {
        val here = present?.let { it.latitude to it.longitude } ?: area.load()
        val sun = here?.let { sunAt(it.first.toDouble(), it.second.toDouble(), utcMs) }
        Now(CLOCK.format(Instant.ofEpochMilli(utcMs).atZone(ZoneId.systemDefault())), sun ?: if (dark) MIDNIGHT else NOON)
    }
}

private val NOON = Sun(heightDeg = 45.0, hourDeg = 0.0)
private val MIDNIGHT = Sun(heightDeg = -45.0, hourDeg = 180.0)

private class LastArea(context: Context) {
    private val preferences = context.getSharedPreferences("daylight", Context.MODE_PRIVATE)

    fun save(area: Pair<Int, Int>) = preferences.edit {
        putInt("latitude", area.first)
        putInt("longitude", area.second)
    }

    /** Null: no drive yet. */
    fun load(): Pair<Int, Int>? {
        if (!preferences.contains("latitude")) return null
        return preferences.getInt("latitude", 0) to preferences.getInt("longitude", 0)
    }
}
