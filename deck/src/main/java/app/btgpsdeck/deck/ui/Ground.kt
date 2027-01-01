package app.btgpsdeck.deck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.text.Normalizer
import java.util.Locale

/** A block that can be tapped anywhere, with its icon on top and its word at the bottom. */
@Composable
internal fun Block(
    text: String, icon: Int, ground: Color, ink: Color, modifier: Modifier, size: TextUnit = 36.sp, onClick: () -> Unit,
) {
    Column(
        modifier.background(ground).clickable(role = Role.Button, onClick = onClick)
            // Less at the end, or "Uygulamalar" breaks on a screen of exactly 1280 px.
            .padding(start = 26.dp, top = 30.dp, end = 18.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(icon, ink, 76.dp)
        Label(text, ink, size, weight = FontWeight.ExtraBold, lineHeight = 1.12.em)
    }
}

private const val LETTER_SIZE = 300

/** Of Hanken Grotesk, as a part of its size. */
private const val CAPITAL_HEIGHT = 0.7f

/** The dots of İ and Ö and the bow of Ğ, above the capital. */
private const val ACCENT_HEIGHT = 0.22f

/** Sizes for a name, until its longest word fits into one line and all of it into three. */
private val NAME_SIZES = listOf(44, 40, 36, 32, 28)

/** A place, as a cover: its name, and below it the letter that it begins with, cut off by the edge of the screen. */
@Composable
internal fun PlaceBlock(name: String, cover: Cover, ink: Color, modifier: Modifier, onClick: () -> Unit) {
    BoxWithConstraints(
        modifier.background(cover.ground).clipToBounds().clickable(role = Role.Button, onClick = onClick),
    ) {
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val height = constraints.maxHeight
        val room = constraints.maxWidth - with(density) { 52.dp.roundToPx() }
        val (size, nameHeight) = rememberFitting(name, NAME_SIZES, 1.14.em, Constraints(maxWidth = room.coerceAtLeast(0)))
        val letter = remember(name, density) {
            coverLetter(name)?.let { measurer.measure(it, letterStyle()) to hasAccentAbove(it) }
        }
        Box(
            Modifier.fillMaxSize().drawBehind {
                val (result, accent) = letter ?: return@drawBehind
                val unit = 1.dp.toPx()
                val capital = LETTER_SIZE * (CAPITAL_HEIGHT + if (accent) ACCENT_HEIGHT else 0f) * unit
                // Never behind the name, as white on the letter is hard to read.
                val foot = maxOf(height + 30 * unit, 30 * unit + nameHeight + 24 * unit + capital)
                drawText(result, cover.letter, Offset(20 * unit, foot - result.firstBaseline))
            }.padding(horizontal = 26.dp, vertical = 30.dp),
            contentAlignment = Alignment.TopStart,
        ) {
            Label(name, ink, size.sp, weight = FontWeight.ExtraBold, maxLines = 3, lineHeight = 1.14.em)
        }
    }
}

/**
 * The first of [sizes] with which no word of [text] is broken and all of it fits into three lines and [room], or else the
 * last one. The second value is how high the text then is.
 */
@Composable
internal fun rememberFitting(text: String, sizes: List<Int>, lineHeight: TextUnit, room: Constraints): Pair<Int, Int> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(text, sizes, room, density) {
        fun measure(size: Int) =
            measurer.measure(text, textStyle(size.sp, FontWeight.ExtraBold, lineHeight), constraints = room, maxLines = 3)
        var last: TextLayoutResult? = null
        var fitting = sizes.last()
        for (size in sizes) {
            val result = measure(size).also { last = it }
            if (result.multiParagraph.intrinsics.minIntrinsicWidth <= room.maxWidth && !result.hasVisualOverflow) {
                fitting = size
                break
            }
        }
        // The last one measured is the one that fits, or else the last size: no need to measure it again.
        fitting to (last ?: measure(fitting)).size.height
    }
}

private fun letterStyle() = textStyle(LETTER_SIZE.sp, FontWeight.ExtraBold, lineHeight = 1.em)

/** The first letter or number of the [name], as a capital of the [language]: in Turkish "i" becomes "İ". Null: it has none. */
internal fun coverLetter(name: String, language: Locale = Locale.getDefault()): String? =
    name.firstOrNull(Char::isLetterOrDigit)?.toString()?.uppercase(language)

private fun hasAccentAbove(letter: String): Boolean =
    Normalizer.normalize(letter, Normalizer.Form.NFD).any { it in '\u0300'..'\u0315' }
