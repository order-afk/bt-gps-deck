package app.btgpsdeck.deck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

@Composable
internal fun Label(
    text: String,
    color: Color = LocalDeckColors.current.ink,
    size: TextUnit = 20.sp,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.SemiBold,
    maxLines: Int = Int.MAX_VALUE,
    lineHeight: TextUnit = 1.25.em,
) {
    BasicText(
        text, modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            color = color, fontSize = size, fontFamily = ROAD, fontWeight = weight, lineHeight = lineHeight,
            fontFeatureSettings = "tnum", // Digits of one width, so that the speed does not jump sideways.
        ),
    )
}

/** For everything that is done while standing still. */
@Composable
internal fun BigButton(
    text: String,
    color: Color = LocalDeckColors.current.ink,
    modifier: Modifier = Modifier.fillMaxWidth(),
    ground: Color = LocalDeckColors.current.button,
    onClick: () -> Unit,
) {
    Box(
        modifier.heightIn(min = 64.dp).clip(RoundedCornerShape(6.dp)).background(ground)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Label(text, color, maxLines = 3)
    }
}

/** A direction sign with its inner line, for the ways out of the deck and onto the road. */
@Composable
internal fun RoadSign(text: String, ground: Color, size: TextUnit, modifier: Modifier, onClick: () -> Unit) {
    val ink = LocalDeckColors.current.onSign
    Box(
        modifier.clip(RoundedCornerShape(10.dp)).background(ground).clickable(role = Role.Button, onClick = onClick)
            .padding(5.dp).border(2.5.dp, ink, RoundedCornerShape(6.dp)).padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Label(text, ink, size, weight = FontWeight.Bold, maxLines = 2)
    }
}

/** Something is wrong right now. Yellow with dark letters, like the signs at roadworks. */
@Composable
internal fun WarningPlate(text: String, size: TextUnit = 20.sp) {
    val colors = LocalDeckColors.current
    Box(
        Modifier.clip(RoundedCornerShape(6.dp)).background(colors.warningSign)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Label(text, colors.onWarningSign, size, weight = FontWeight.Bold)
    }
}
