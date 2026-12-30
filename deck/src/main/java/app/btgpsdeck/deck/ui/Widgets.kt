package app.btgpsdeck.deck.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
    autoSize: TextAutoSize? = null,
    align: TextAlign = TextAlign.Unspecified,
) {
    BasicText(
        text, modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis, autoSize = autoSize,
        style = textStyle(size, weight, lineHeight).copy(color = color, textAlign = align),
    )
}

/** A line is exactly as high as [lineHeight] says, with the letters in its middle. */
internal fun textStyle(size: TextUnit, weight: FontWeight, lineHeight: TextUnit) = TextStyle(
    fontSize = size, fontFamily = HANKEN, fontWeight = weight, lineHeight = lineHeight,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

/** For everything that is done while standing still. */
@Composable
internal fun BigButton(text: String, onClick: () -> Unit) {
    val colors = LocalDeckColors.current
    Box(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).background(colors.button)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Label(text, maxLines = 3, weight = FontWeight.Bold)
    }
}

/** Always next to a word that says the same. */
@Composable
internal fun Icon(id: Int, color: Color, size: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(id), contentDescription = null, modifier.size(size), colorFilter = ColorFilter.tint(color))
}
