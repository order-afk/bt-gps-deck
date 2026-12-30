package app.btgpsdeck.deck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.btgpsdeck.core.Light
import app.btgpsdeck.deck.R

/** Home, and pause or play, above the map. There is no room for words, so a sign says that the map gets no position. */
@Composable
internal fun MapButtons(light: Light, hasPosition: Boolean, playing: Boolean, home: () -> Unit, toggleMusic: () -> Unit) {
    val palette = palette(light, if (hasPosition) Weather.CLEAR else Weather.FOG)
    Row(Modifier.clip(RoundedCornerShape(16.dp))) {
        if (hasPosition) {
            MapButton(stringResource(R.string.go_home), R.drawable.ic_horizon, palette.onGo, palette.go, home)
        } else {
            MapButton(stringResource(R.string.go_home_no_position), R.drawable.ic_warning, palette.onWarning, palette.warning, home)
        }
        val icon = if (playing) R.drawable.ic_pause else R.drawable.ic_play
        MapButton(stringResource(if (playing) R.string.pause else R.string.play), icon, palette.onGround, palette.music, toggleMusic)
    }
}

@Composable
private fun MapButton(name: String, icon: Int, ink: Color, ground: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(144.dp, 128.dp).background(ground).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, ink, 72.dp)
    }
}
