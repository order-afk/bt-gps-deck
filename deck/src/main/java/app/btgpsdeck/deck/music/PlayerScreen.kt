package app.btgpsdeck.deck.music

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import app.btgpsdeck.deck.R
import app.btgpsdeck.deck.apps.InstalledApp
import app.btgpsdeck.deck.ui.BigButton
import app.btgpsdeck.deck.ui.Label

/**
 * One app, or [none]. [players] are the packages that answer to music buttons. [apps] is null while they are looked up.
 */
@Composable
internal fun PlayerScreen(
    title: Int, help: Int, none: Int,
    apps: List<InstalledApp>?, players: Set<String>, chosen: String?, choose: (String?) -> Unit,
) {
    // An app that plays only after it was opened by hand, like some radios, is not among the players.
    var showsAll by remember { mutableStateOf(false) }
    Label(stringResource(title), size = 32.sp)
    Label(stringResource(help))

    @Composable
    fun Choice(name: String, packageName: String?) =
        BigButton(if (packageName == chosen) stringResource(R.string.item_done, name) else name) { choose(packageName) }

    Choice(stringResource(none), null)
    for (app in apps.orEmpty()) {
        val packageName = app.component.packageName
        if (showsAll || packageName in players || packageName == chosen) Choice(app.name, packageName)
    }
    if (!showsAll) BigButton(stringResource(R.string.player_show_all)) { showsAll = true }
}
