package app.btgpsdeck.core.cover

import kotlin.math.roundToInt

/** Everything on the music screen, as opaque ARGB. Whatever the cover, words have a contrast of at least 7:1. */
data class MusicColors(
    /** The whole sky of the music screen. */
    val flood: Int,
    val onFlood: Int,
    /** Quieter words on [flood]. */
    val soft: Int,
    /** The empty part of a bar on [flood], and the full one. */
    val track: Int,
    val bar: Int,
    /** The buttons left and right of [play], with [onFlood] on them. */
    val side: Int,
    val play: Int,
    val onPlay: Int,
)

private const val WHITE = 0xFFFFFFFF.toInt()
private const val BLACK = 0xFF000000.toInt()
private const val INK = 0xFF14171F.toInt()

/** At night the words give off a little less light, too. */
private const val NIGHT_INK = 0xFFE3E8F2.toInt()

/** Enough to leave room for words that are quieter and still have their 7:1. */
private const val STRONG = 9.0
private const val READABLE = 7.0

/** A darkened yellow is mud, and a deep one is olive. */
private val YELLOW_HUES = 72.0..118.0
private const val BROWN_HUE = 65.0

/** How far the lightness moves between two looks at the contrast. */
private const val STEP = 0.005

/** Prosona's rule for a page in the colour of its book. [dark] is for the evening and the night. */
fun musicColors(seed: CoverSeed, dark: Boolean): MusicColors = if (dark) night(seed) else day(seed)

private fun day(seed: CoverSeed): MusicColors {
    // Darkening dulls a colour; this gives a little back.
    val chroma = if (!seed.isGrey && seed.lightness < 0.68) minOf(seed.chroma * 1.15, 0.20) else seed.chroma
    if (!seed.isGrey && (seed.lightness >= 0.68 || seed.hue in YELLOW_HUES)) {
        val flood = Oklch(maxOf(seed.lightness, 0.80), chroma.coerceIn(0.09, 0.16), seed.hue).toArgb()
        return build(flood, INK, side = mix(flood, WHITE, 0.35), play = INK, onPlay = flood, track = mix(flood, INK, 0.28), bar = INK)
    }
    val flood = Oklch(minOf(seed.lightness, 0.56), chroma, seed.hue).darkenedFor(WHITE)
    return build(flood, WHITE, side = mix(flood, BLACK, 0.35), play = WHITE, onPlay = flood, track = mix(flood, WHITE, 0.28), bar = WHITE)
}

private fun night(seed: CoverSeed): MusicColors {
    val hue = if (!seed.isGrey && seed.hue in YELLOW_HUES) BROWN_HUE else seed.hue
    val flood = Oklch(0.42, minOf(seed.chroma, 0.13), hue).darkenedFor(NIGHT_INK)
    // As bright as it can be without shining: the largest button is still found first.
    val play = shares(0.30).map { mix(flood, WHITE, it) }.first { contrast(NIGHT_INK, it) >= READABLE }
    val side = mix(flood, BLACK, 0.35)
    // The bars are large, so the full part is dimmer than words, and the empty one darker than the screen.
    return build(flood, NIGHT_INK, side, play, onPlay = NIGHT_INK, track = side, bar = mix(NIGHT_INK, flood, 0.45))
}

private fun build(flood: Int, onFlood: Int, side: Int, play: Int, onPlay: Int, track: Int, bar: Int) = MusicColors(
    flood, onFlood,
    soft = shares(0.30).map { mix(onFlood, flood, it) }.first { contrast(it, flood) >= READABLE },
    track, bar, side, play, onPlay,
)

/** From [most] down to nothing. */
private fun shares(most: Double): Sequence<Double> = generateSequence(most) { if (it > 0) maxOf(it - 0.02, 0.0) else null }

private fun Oklch.darkenedFor(words: Int): Int {
    var color = this
    while (contrast(color.toArgb(), words) < STRONG && color.lightness > 0) color = color.copy(lightness = color.lightness - STEP)
    return color.toArgb()
}

/** [from] with [share] of [to] mixed in, channel by channel. */
private fun mix(from: Int, to: Int, share: Double): Int = listOf(16, 8, 0).fold(0xFF) { argb, shift ->
    val a = from shr shift and 0xFF
    val b = to shr shift and 0xFF
    (argb shl 8) or (a + (b - a) * share).roundToInt()
}
