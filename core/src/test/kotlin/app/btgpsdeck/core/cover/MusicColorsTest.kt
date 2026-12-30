package app.btgpsdeck.core.cover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class MusicColorsTest {
    /** Written here on its own, so that a mistake in the rule's own copy shows. */
    private fun luminance(argb: Int): Double = listOf(16 to 0.2126, 8 to 0.7152, 0 to 0.0722).sumOf { (shift, weight) ->
        val c = (argb shr shift and 0xFF) / 255.0
        weight * if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun contrast(a: Int, b: Int): Double {
        val (dark, light) = listOf(luminance(a), luminance(b)).sorted()
        return (light + 0.05) / (dark + 0.05)
    }

    private val seeds = buildList {
        add(CoverSeed.GREY)
        for (argb in listOf(0xFFFFFF, 0x000000, 0x5A2EA6, 0xFFFF00, 0xFF0000, 0x00FF00, 0x0000FF)) {
            add(CoverSeed.ofColor(argb or (0xFF shl 24)))
        }
        for (hue in 0 until 360 step 10) for (lightness in listOf(0.13, 0.4, 0.6, 0.67, 0.69, 0.95)) {
            for (chroma in listOf(0.0, 0.05, 0.15, 0.32)) add(CoverSeed(lightness, chroma, hue.toDouble()))
        }
    }

    @Test
    fun `words can be read on the colours of every cover`() {
        for (seed in seeds) for (dark in listOf(false, true)) with(musicColors(seed, dark)) {
            val pairs = mapOf("flood" to (onFlood to flood), "soft" to (soft to flood), "side" to (onFlood to side), "play" to (onPlay to play))
            for ((name, pair) in pairs) {
                val contrast = contrast(pair.first, pair.second)
                assertTrue("$name of $seed, dark $dark: only $contrast", contrast >= 7.0)
            }
            val level = contrast(bar, track)
            assertTrue("level of $seed, dark $dark: only $level", level >= 3.0)
        }
    }

    @Test
    fun `nothing large shines in the dark`() {
        for (seed in seeds) with(musicColors(seed, dark = true)) {
            for (area in listOf(flood, side, play)) assertTrue("$seed shines", luminance(area) <= 0.1)
            assertTrue("bar of $seed shines", luminance(bar) <= 0.35)
        }
    }

    @Test
    fun `colour of a cover is its strongest one, and grey only if there is none`() {
        val grey = 0xFF808080.toInt()
        val red = 0xFFD02030.toInt()
        val spot = CoverSeed.of(IntArray(1000) { if (it < 100) red else grey })
        assertEquals(CoverSeed.ofColor(red).hue, spot.hue, 1.0)
        assertEquals(CoverSeed.GREY, CoverSeed.of(IntArray(1000) { if (it < 10) red else grey }))
        assertEquals("see-through", CoverSeed.GREY, CoverSeed.of(IntArray(1000)))
    }
}
