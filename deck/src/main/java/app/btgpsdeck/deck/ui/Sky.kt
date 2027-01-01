package app.btgpsdeck.deck.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.unit.dp
import app.btgpsdeck.core.Light
import app.btgpsdeck.core.Sun
import kotlin.math.sqrt

/** The shapes are drawn for this size and then stretched to the screen. */
private const val WIDTH = 1280f
private const val HEIGHT = 520f

private const val FAR = "M0 420 L120 372 L214 402 L356 330 L470 392 L560 362 L700 424 L812 376 L934 318 L1056 380 " +
    "L1150 346 L1280 396 V520 H0Z"
private const val HILLS = "M0 452 C150 404 330 416 500 446 S820 470 980 424 S1200 414 1280 434 V520 H0Z"
private const val NEAR = "M0 486 C240 456 460 470 700 482 S1100 486 1280 462 V520 H0Z"
private const val ROAD_PATH = "M590 520 C640 498 716 492 700 480 C684 470 640 466 664 455 L676 455 " +
    "C658 466 724 470 734 482 C744 496 700 504 690 520Z"

/** The upper edge of the lower sky at this height, with a slight wave. */
private fun band(y: Int, wave: Int) =
    "M0 $y C220 ${y - wave} 420 ${y + wave} 660 $y S1080 ${y - wave} 1280 $y V520 H0Z"

/** Read once: a string is a lot of work for a parser, and the shapes never change. */
private fun nodes(data: String): List<PathNode> = PathParser().parsePathString(data).toNodes()

private val FAR_NODES = nodes(FAR)
private val HILLS_NODES = nodes(HILLS)
private val NEAR_NODES = nodes(NEAR)
private val ROAD_NODES = nodes(ROAD_PATH)
private val UPPER_NODES = nodes(band(262, 18))
private val LOWER_NODES = nodes(band(338, 14))
private val UPPER_EVENING_NODES = nodes(band(330, 18))
private val LOWER_EVENING_NODES = nodes(band(372, 14))

private val STARS = listOf(
    Offset(560f, 70f), Offset(640f, 190f), Offset(690f, 60f), Offset(900f, 230f), Offset(960f, 70f), Offset(1080f, 200f),
    Offset(1190f, 230f),
)

/** Of the sky on a screen of 16:10, for which the places of sun and moon are meant. */
private const val USUAL_HEIGHT = 512f

/** The sun or the moon. */
@Immutable
internal class Disc(val x: Float, val y: Float, val radius: Float) {
    /** The mountains are stretched to the screen, so what goes down behind them has to follow. */
    fun inSkyOf(height: Float) = Disc(x, y * height / USUAL_HEIGHT, radius)
}

private const val SUN_FROM_X = 740f
private const val SUN_TO_RIGHT = 360f

/**
 * The sun crosses the sky from left to right in a strip between the speed and the clock, on a screen of this [width],
 * and goes down behind the far mountains.
 */
internal fun discOf(sun: Sun, width: Float): Disc {
    if (sun.light == Light.NIGHT) return Disc((SUN_FROM_X + width - SUN_TO_RIGHT) / 2, 150f, 50f)
    val way = ((sun.hourDeg + 100) / 200).coerceIn(0.0, 1.0).toFloat()
    val height = sun.heightDeg.toFloat()
    // The first degrees are the ones that change the light, so they get more room than those around noon.
    val y = if (height > 0) 400 - 290 * sqrt((height / 70).coerceAtMost(1f)) else 400 - height * 12
    return Disc(SUN_FROM_X + way * (width - SUN_TO_RIGHT - SUN_FROM_X), y, if (sun.light == Light.LOW) 70f else 64f)
}

/**
 * The landscape behind the words. It only shows what is known: no far mountains in the haze, no sun in the fog. [sun] is
 * null where there is none to show. [disc] is for a sun that is put where it is meant to be, whatever the time.
 */
@Composable
internal fun Sky(palette: Palette, light: Light, weather: Weather, sun: Sun?, modifier: Modifier, disc: Disc? = null) {
    val land = palette.land
    // In low light the sky is dark on top and bright at the horizon, so the bright part stays below the words.
    val evening = light == Light.LOW && weather != Weather.FOG
    Spacer(
        modifier.drawWithCache {
            val unit = 1.dp.toPx()
            val toScreen = Matrix().apply { scale(size.width / WIDTH, size.height / HEIGHT) }
            fun shape(nodes: List<PathNode>) = nodes.toPath().apply { transform(toScreen) }
            val upper = shape(if (evening) UPPER_EVENING_NODES else UPPER_NODES)
            val lower = shape(if (evening) LOWER_EVENING_NODES else LOWER_NODES)
            val far = shape(FAR_NODES)
            val hills = shape(HILLS_NODES)
            val near = shape(NEAR_NODES)
            val road = shape(ROAD_NODES)
            val inSky = (disc ?: sun?.let { discOf(it, size.width / unit) })?.inSkyOf(size.height / unit)
            val moon = inSky?.takeIf { light == Light.NIGHT }?.let { crescent(it, unit) }
            onDrawBehind {
                drawRect(land.sky)
                drawPath(upper, land.band)
                drawPath(lower, land.haze)
                if (moon != null) {
                    drawPath(moon, palette.sun)
                    for (star in STARS) drawCircle(palette.sun.copy(alpha = 0.6f), 2.5f * unit, star * unit)
                } else if (inSky != null) {
                    drawCircle(palette.sun, inSky.radius * unit, Offset(inSky.x, inSky.y) * unit)
                }
                if (weather != Weather.HAZE) drawPath(far, land.far)
                drawPath(hills, land.hills)
                drawPath(near, land.near)
                if (weather != Weather.FOG) drawPath(road, land.road)
            }
        },
    )
}

private fun crescent(disc: Disc, unit: Float): Path {
    fun circle(x: Float, y: Float, radius: Float) =
        Path().apply { addOval(Rect(Offset(x, y) * unit, radius * unit)) }
    val shadow = circle(disc.x + disc.radius * 0.48f, disc.y - disc.radius * 0.28f, disc.radius * 0.92f)
    return Path.combine(PathOperation.Difference, circle(disc.x, disc.y, disc.radius), shadow)
}
