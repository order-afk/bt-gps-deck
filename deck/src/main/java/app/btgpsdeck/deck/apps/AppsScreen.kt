package app.btgpsdeck.deck.apps

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.btgpsdeck.core.Light
import app.btgpsdeck.deck.ui.DrivingScreen
import app.btgpsdeck.deck.ui.Label
import app.btgpsdeck.deck.ui.Outlook
import app.btgpsdeck.deck.ui.SETTINGS_TILE
import app.btgpsdeck.deck.ui.SideColumn
import app.btgpsdeck.deck.ui.palette

/** A home app has to lead to the other apps, or it would lock them away. [apps] is null while they are looked up. */
@Composable
internal fun AppsScreen(
    apps: List<InstalledApp>?, outlook: Outlook, light: Light, open: (InstalledApp) -> Unit, home: () -> Unit,
) {
    val palette = palette(light)
    DrivingScreen(palette.block(SETTINGS_TILE)) {
        Row(Modifier.fillMaxSize()) {
            SideColumn(outlook, light, home)
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                // Half a row is left at the edge, as a sign that it scrolls.
                val height = maxHeight / 3.5f
                LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize()) {
                    items(apps.orEmpty(), key = { it.component }) { app ->
                        Column(
                            Modifier.height(height).clickable(role = Role.Button) { open(app) }.padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Image(app.icon, contentDescription = null, Modifier.size(88.dp))
                            Label(app.name, palette.onGround, 30.sp, weight = FontWeight.Bold, maxLines = 2, lineHeight = 1.15.em)
                        }
                    }
                }
            }
        }
    }
}
