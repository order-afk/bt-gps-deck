package app.btgpsdeck.deck.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.btgpsdeck.core.Light
import org.junit.Assert.assertTrue
import org.junit.Test

/** The part of [this] that a driver reads against [ground], from 1 to 21. 7 is what the design asks for. */
private fun Color.contrast(ground: Color): Float {
    val (dark, light) = listOf(luminance(), ground.luminance()).sorted()
    return (light + 0.05f) / (dark + 0.05f)
}

class PaletteTest {
    private val skies = buildMap {
        for (light in Light.entries) {
            for (weather in Weather.entries) put("$light $weather", light to palette(light, weather))
            put("$light parking", light to parkingPalette(light))
        }
    }

    private fun check(name: String, text: Color, ground: Color) {
        val contrast = text.contrast(ground)
        assertTrue("$name: only $contrast", contrast >= 7f)
    }

    @Test
    fun `every word can be read on whatever it stands on`() {
        for ((name, sky) in skies) {
            val palette = sky.second
            // In low light the lower bands begin below the words, see Sky.
            val clearEvening = palette === palette(Light.LOW)
            val behind = with(palette.land) { if (clearEvening) listOf(this.sky) else listOf(this.sky, band, haze) }
            for (ground in behind) check("$name sky", palette.ink, ground)
            check("$name go", palette.onGo, palette.go)
            check("$name all", palette.onGround, palette.all)
            check("$name music", palette.onGround, palette.music)
            check("$name music, second line", palette.soft, palette.music)
            check("$name play", palette.music, palette.play)
            check("$name warning", palette.onWarning, palette.warning)
            palette.covers.forEachIndexed { index, cover -> check("$name place $index", palette.onGround, cover.ground) }
            for (tile in TILES) check("$name tile", palette.onGround, palette.block(tile))
        }
        for (forms in listOf(DAY, NIGHT)) for (ground in listOf(forms.ground, forms.button)) {
            check("forms", forms.ink, ground)
            if (ground == forms.ground) check("forms alert", forms.alert, ground)
        }
    }

    @Test
    fun `nothing large shines at night, not even when the signal or the power is gone`() {
        for ((name, sky) in skies) {
            val (light, palette) = sky
            if (light != Light.NIGHT) continue
            val large = with(palette.land) { listOf(this.sky, band, haze, far, hills, near) } +
                listOf(palette.go, palette.all, palette.music) + palette.covers.flatMap { listOf(it.ground, it.letter) } + TILES.map(palette::block)
            for (area in large) assertTrue("$name: $area shines", area.luminance() <= 0.1f)
        }
        assertTrue(NIGHT.ground.luminance() <= 0.1f && NIGHT.button.luminance() <= 0.1f)
    }

    @Test
    fun `places can be told apart in every light`() {
        for (light in Light.entries) {
            val grounds = palette(light).covers.map { it.ground }
            assertTrue("$light", grounds.toSet().size == grounds.size)
        }
    }
}
