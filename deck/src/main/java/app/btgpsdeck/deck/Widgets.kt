package app.btgpsdeck.deck

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val WARNING = Color(0xFFFFB74D)
internal val SURFACE = Color(0xFF37474F)

@Composable
internal fun Label(text: String, color: Color = Color.White, size: TextUnit = 20.sp) {
    BasicText(text, style = TextStyle(color = color, fontSize = size))
}

@Composable
internal fun BigButton(text: String, color: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).background(SURFACE)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 24.dp, vertical = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Label(text, color)
    }
}
