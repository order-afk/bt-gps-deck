package app.btgpsdeck.deck.ui

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.edit
import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.Light
import app.btgpsdeck.core.sunAt
import app.btgpsdeck.deck.R
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** The typeface comes from road signs, like the rest of the look: made to be read at a glance from a moving car. */
internal val ROAD = FontFamily(
    Font(R.font.overpass_semibold, FontWeight.SemiBold),
    Font(R.font.overpass_bold, FontWeight.Bold),
)

/** Colors have the meaning they have on Turkish roads: motorway green, state road blue, roadworks yellow. */
internal class DeckColors(
    val dark: Boolean,
    val ground: Color,
    val ink: Color,
    val quiet: Color,
    /** For words about a problem, straight on the [ground]. */
    val alert: Color,
    val button: Color,
    val mapSign: Color,
    val placeSign: Color,
    val onSign: Color,
    val warningSign: Color,
    val onWarningSign: Color,
    val live: Color,
)

internal val DAY = DeckColors(
    dark = false,
    ground = Color(0xFFE3E7E8),
    ink = Color(0xFF14191C),
    quiet = Color(0xFF47535A),
    alert = Color(0xFF7A3E00),
    button = Color(0xFFCBD2D5),
    mapSign = Color(0xFF00603F),
    placeSign = Color(0xFF0A479C),
    onSign = Color.White,
    warningSign = Color(0xFFFFC72C),
    onWarningSign = Color(0xFF14191C),
    live = Color(0xFF00603F),
)

/** Every surface gives off little light, and the text only as much as it needs. */
internal val NIGHT = DeckColors(
    dark = true,
    ground = Color(0xFF0E1316),
    ink = Color(0xFFC6CFD2),
    quiet = Color(0xFF8D999F),
    alert = Color(0xFFE0A93B),
    button = Color(0xFF222B30),
    mapSign = Color(0xFF0C4532),
    placeSign = Color(0xFF123764),
    onSign = Color(0xFFD5DEDF),
    warningSign = Color(0xFFC8962B),
    onWarningSign = Color(0xFF0E1316),
    live = Color(0xFF3FA47C),
)

internal val LocalDeckColors = staticCompositionLocalOf { NIGHT }

private const val LOOK_AGAIN_MS = 60_000L

/**
 * Night begins when the sun sets where the car is, so nobody has to switch anything. Until the first position the area
 * of the last drive counts, and before the very first drive the tablet's own setting.
 */
@Composable
internal fun rememberNight(here: Fix?): Boolean {
    val context = LocalContext.current
    val area = remember { LastArea(context) }
    val atStart = remember { area.isNight() }
    val night by produceState(atStart, here != null) {
        if (here != null) area.save(here)
        while (true) {
            value = area.isNight()
            delay(LOOK_AGAIN_MS)
        }
    }
    return night ?: isSystemInDarkTheme()
}

/** Kept in whole degrees. That is exact to a few minutes of sunset, and says no more than the region. */
private class LastArea(context: Context) {
    private val preferences = context.getSharedPreferences("daylight", Context.MODE_PRIVATE)

    fun save(here: Fix) = preferences.edit {
        putInt("latitude", here.latitude.roundToInt())
        putInt("longitude", here.longitude.roundToInt())
    }

    /** Null: no drive yet. */
    fun isNight(): Boolean? {
        if (!preferences.contains("latitude")) return null
        val latitude = preferences.getInt("latitude", 0).toDouble()
        val longitude = preferences.getInt("longitude", 0).toDouble()
        return sunAt(latitude, longitude, System.currentTimeMillis()).light == Light.NIGHT
    }
}
