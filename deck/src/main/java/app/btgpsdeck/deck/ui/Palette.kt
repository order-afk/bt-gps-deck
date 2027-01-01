package app.btgpsdeck.deck.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import app.btgpsdeck.core.Light
import app.btgpsdeck.deck.PLACE_COLORS

/** The landscape from top to bottom. Words of the driver's screens stand on [sky], [band], [haze] and [far]. */
@Immutable
internal class Land(
    val sky: Color, val band: Color, val haze: Color, val far: Color, val hills: Color, val near: Color, val road: Color,
)

/** A place on the ground, with the large letter that its name begins with. */
@Immutable
internal class Cover(val ground: Color, val letter: Color)

@Immutable
internal class Palette(
    val land: Land,
    val ink: Color,
    /** The dot next to "Canlı". */
    val live: Color,
    /** At night it is the moon's. */
    val sun: Color,
    /** The largest block on the ground: the way to the map. */
    val go: Color,
    val onGo: Color,
    /** The block that leads to everything else. */
    val all: Color,
    val onGround: Color,
    /** The block with the music, and on it the quieter words and the round button. */
    val music: Color,
    val soft: Color,
    val play: Color,
    private val tint: Color,
    private val letterTint: Color,
    private val tintAmount: Float,
    val warning: Color,
    val onWarning: Color = Color(0xFF0A2A33),
) {
    /** Any other block, whose [day] color follows the light and the weather. */
    fun block(day: Color) = lerp(day, tint, tintAmount)

    /** In the order of [app.btgpsdeck.deck.Place.color]. */
    val covers = COVERS.map { Cover(block(it.ground), lerp(it.letter, letterTint, tintAmount)) }
}

/** By day. Light and weather change them less than they differ from each other. */
private val COVERS = listOf(
    Cover(Color(0xFF0B5C6B), Color(0xFF1688A0)),
    Cover(Color(0xFF0D4A3F), Color(0xFF1F7D69)),
    Cover(Color(0xFF7A2348), Color(0xFFB23C6E)),
    Cover(Color(0xFF23508F), Color(0xFF3F78C4)),
    Cover(Color(0xFF4B2A6B), Color(0xFF7B4BA6)),
    Cover(Color(0xFF5B4312), Color(0xFF8F6D26)),
).also { check(it.size == PLACE_COLORS) }

internal val ADD_TILE = Color(0xFF17404A)
internal val MUSIC_TILE = Color(0xFF5A2EA6)
internal val RADIO_TILE = Color(0xFF7A2348)
internal val APPS_TILE = Color(0xFF23508F)
internal val SETUP_TILE = Color(0xFF2E4A52)
internal val SETTINGS_TILE = Color(0xFF1B353D)

/** Everything besides [Palette.covers] that goes through [Palette.block]. */
internal val TILES = listOf(ADD_TILE, MUSIC_TILE, RADIO_TILE, APPS_TILE, SETUP_TILE, SETTINGS_TILE)

private val INK = Color(0xFF0A2A33)
private val YELLOW = Color(0xFFFFD23F)
private val NIGHT_YELLOW = Color(0xFFC8962B)

private val DAY_CLEAR = Palette(
    Land(
        sky = Color(0xFFB9E0EF), band = Color(0xFFCDEAF3), haze = Color(0xFFE2F4F6), far = Color(0xFF8FC0BD),
        hills = Color(0xFF4E9A8E), near = Color(0xFF1F7468), road = Color(0xFFE2F4F6),
    ),
    ink = INK, live = Color(0xFF0B6B52), sun = YELLOW, go = YELLOW, onGo = INK,
    all = Color(0xFF17404A), onGround = Color.White,
    music = Color(0xFF0A2A33), soft = Color(0xFFBFD6DC), play = Color(0xFFFFFFFF),
    tint = INK, letterTint = INK, tintAmount = 0f, warning = YELLOW,
)

private val LOW_CLEAR = Palette(
    Land(
        sky = Color(0xFF27407F), band = Color(0xFF6B5A9A), haze = Color(0xFFF0A06E), far = Color(0xFF7A5C95),
        hills = Color(0xFF4F4583), near = Color(0xFF312F66), road = Color(0xFFF0A06E),
    ),
    ink = Color.White, live = Color(0xFF7FE0B8), sun = Color(0xFFFFE0A3), go = Color(0xFFFFB257), onGo = Color(0xFF231F4D),
    all = Color(0xFF2B2A5C), onGround = Color.White,
    music = Color(0xFF1B1A42), soft = Color(0xFFC9C6E8), play = Color(0xFFFFFFFF),
    tint = Color(0xFF2A1A52), letterTint = Color(0xFF6A3F9E), tintAmount = 0.35f, warning = YELLOW,
)

/** Every surface gives off little light, and the text only as much as it needs. */
private val NIGHT_CLEAR = Palette(
    Land(
        sky = Color(0xFF0A1330), band = Color(0xFF0F1B42), haze = Color(0xFF162656), far = Color(0xFF1C2D5E),
        hills = Color(0xFF13214A), near = Color(0xFF0C1738), road = Color(0xFF24386F),
    ),
    ink = Color(0xFFCFDAF2), live = Color(0xFF5CC79E), sun = Color(0xFFD5DFF5),
    go = Color(0xFF27468A), onGo = Color(0xFFE1EAFF),
    all = Color(0xFF101A3B), onGround = Color(0xFFCFDAF2),
    music = Color(0xFF070D22), soft = Color(0xFF94A2C6), play = Color(0xFFB9C7E6),
    tint = Color(0xFF070D22), letterTint = Color(0xFF070D22), tintAmount = 0.6f, warning = NIGHT_YELLOW, onWarning = Color(0xFF070D22),
)

private val DAY_FOG = Palette(
    Land(
        sky = Color(0xFFC3CDD2), band = Color(0xFFBBC6CB), haze = Color(0xFFB3BFC5), far = Color(0xFFABB8BE),
        hills = Color(0xFFA0AEB5), near = Color(0xFF92A2AA), road = Color(0xFFB3BFC5),
    ),
    ink = Color(0xFF10242B), live = INK, sun = YELLOW, go = Color(0xFFE9EFF1), onGo = Color(0xFF10242B),
    all = Color(0xFF34494F), onGround = Color.White,
    music = Color(0xFF23363D), soft = Color(0xFFC6D2D6), play = Color(0xFFFFFFFF),
    tint = Color(0xFF41555B), letterTint = Color(0xFF61777E), tintAmount = 0.85f, warning = YELLOW,
)

private val LOW_FOG = Palette(
    Land(
        sky = Color(0xFF43525D), band = Color(0xFF3F4D58), haze = Color(0xFF3B4852), far = Color(0xFF36424B),
        hills = Color(0xFF303B43), near = Color(0xFF2A343B), road = Color(0xFF3B4852),
    ),
    ink = Color.White, live = Color.White, sun = YELLOW, go = Color(0xFFC3CED3), onGo = Color(0xFF10242B),
    all = Color(0xFF1C252A), onGround = Color.White,
    music = Color(0xFF161E22), soft = Color(0xFFB9C4C9), play = Color(0xFFE6EDEF),
    tint = Color(0xFF26323A), letterTint = Color(0xFF45555F), tintAmount = 0.85f, warning = YELLOW,
)

private val NIGHT_FOG = Palette(
    Land(
        sky = Color(0xFF1B2329), band = Color(0xFF1D262C), haze = Color(0xFF20292F), far = Color(0xFF232D33),
        hills = Color(0xFF1E272D), near = Color(0xFF182025), road = Color(0xFF20292F),
    ),
    ink = Color(0xFFD3DCDF), live = Color(0xFFD3DCDF), sun = NIGHT_YELLOW, go = Color(0xFF33424A), onGo = Color(0xFFE6EDEF),
    all = Color(0xFF10171B), onGround = Color(0xFFD3DCDF),
    music = Color(0xFF0A0F12), soft = Color(0xFF9FABB0), play = Color(0xFFB4BFC4),
    tint = Color(0xFF141B20), letterTint = Color(0xFF2A353B), tintAmount = 0.85f, warning = NIGHT_YELLOW, onWarning = Color(0xFF070D22),
)

/** The power is gone: one amber evening for the whole screen. */
private val DAY_PARKING = Palette(
    Land(
        sky = Color(0xFFF2B84B), band = Color(0xFFF6C96F), haze = Color(0xFFFADB9B), far = Color(0xFFC99A5B),
        hills = Color(0xFF8E7350), near = Color(0xFF4E5148), road = Color(0xFFFADB9B),
    ),
    ink = INK, live = INK, sun = Color(0xFFFFF1C9), go = INK, onGo = Color.White,
    all = INK, onGround = Color.White,
    music = Color(0xFF0A2A33), soft = Color(0xFFBFD6DC), play = Color(0xFFFFFFFF),
    tint = INK, letterTint = INK, tintAmount = 0f, warning = YELLOW,
)

private val DARK_PARKING = Palette(
    Land(
        sky = Color(0xFF3A2708), band = Color(0xFF4A3310), haze = Color(0xFF5A4018), far = Color(0xFF3D2C12),
        hills = Color(0xFF2C200F), near = Color(0xFF1E1710), road = Color(0xFF5A4018),
    ),
    ink = Color(0xFFFFE2AE), live = Color(0xFFFFE2AE), sun = Color(0xFF8A6A2E), go = Color(0xFF070D22), onGo = Color(0xFFFFE2AE),
    all = Color(0xFF070D22), onGround = Color(0xFFFFE2AE),
    music = Color(0xFF070D22), soft = Color(0xFFCDB58B), play = Color(0xFFFFE2AE),
    tint = Color(0xFF070D22), letterTint = Color(0xFF070D22), tintAmount = 0.6f, warning = NIGHT_YELLOW, onWarning = Color(0xFF070D22),
)

internal fun palette(light: Light, weather: Weather = Weather.CLEAR): Palette {
    val fog = weather == Weather.FOG
    return when (light) {
        Light.DAY -> if (fog) DAY_FOG else DAY_CLEAR
        Light.LOW -> if (fog) LOW_FOG else LOW_CLEAR
        Light.NIGHT -> if (fog) NIGHT_FOG else NIGHT_CLEAR
    }
}

internal fun parkingPalette(light: Light): Palette = if (light == Light.DAY) DAY_PARKING else DARK_PARKING
