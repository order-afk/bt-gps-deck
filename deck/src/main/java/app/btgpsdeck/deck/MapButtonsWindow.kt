package app.btgpsdeck.deck

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
import android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
import android.view.WindowManager.LayoutParams.WRAP_CONTENT
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.btgpsdeck.deck.music.Reach
import app.btgpsdeck.deck.music.SoundRemote
import app.btgpsdeck.deck.music.Source
import app.btgpsdeck.deck.ui.MapButtons
import app.btgpsdeck.deck.ui.knobOf
import app.btgpsdeck.deck.ui.outlook
import app.btgpsdeck.deck.ui.rememberNow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * From the edge of the map to the buttons. The own buttons of Organic Maps end 56 dp from there, so this is in dp like those,
 * and not in parts of the screen. On large tablets, by its own measure, they end 64 dp from there.
 */
private const val FROM_EDGE_DP = 70
private const val FROM_EDGE_LARGE_DP = 78
private const val LARGE_FROM_DP = 720
private const val FROM_BOTTOM_DP = 16

/**
 * Two buttons over the map, and over any other app. They are optional: without the permission to display over other apps
 * nothing is shown. Only for the main thread. It draws and listens to players only while it is shown.
 */
internal class MapButtonsWindow(private val context: Context, private val scope: CoroutineScope) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val sound = SoundRemote(context, scope)
    private var view: ComposeView? = null
    private var owner: Owner? = null
    private var starting: Job? = null

    fun show(wanted: Boolean) {
        if (wanted == (view != null)) return
        if (!wanted) close() else if (Settings.canDrawOverlays(context)) open()
    }

    private fun open() {
        val owner = Owner()
        val view = ComposeView(context).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent { Buttons() }
        }
        // It never takes the keyboard or the back button from the map, and only the touches on itself.
        val place = WindowManager.LayoutParams(
            WRAP_CONTENT, WRAP_CONTENT, TYPE_APPLICATION_OVERLAY, FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT,
        ).apply {
            val density = context.resources.displayMetrics.density
            gravity = Gravity.BOTTOM or Gravity.END
            val isLarge = context.resources.configuration.smallestScreenWidthDp >= LARGE_FROM_DP
            x = ((if (isLarge) FROM_EDGE_LARGE_DP else FROM_EDGE_DP) * density).toInt()
            y = (FROM_BOTTOM_DP * density).toInt()
            title = context.getString(R.string.setup_buttons)
        }
        try {
            windows.addView(view, place)
        } catch (e: WindowManager.BadTokenException) {
            // Taken away in this moment, or by EMUI in its own way. The bridge must not end for it.
            context.log("buttons over the map: refused, ${e.message}")
            owner.end()
            return
        }
        this.view = view
        this.owner = owner
        sound.start()
    }

    private fun close() {
        starting?.cancel()
        sound.stop()
        windows.removeViewImmediate(view)
        owner?.end()
        view = null
        owner = null
    }

    @Composable
    private fun Buttons() {
        val state by DeckLinkService.state.collectAsState()
        val music by sound.music.music.collectAsState()
        val chosenRadio by sound.radio.radio.collectAsState()
        val source by sound.source.collectAsState()
        val radio = chosenRadio.takeIf { source == Source.RADIO }
        val now = rememberNow(state.lastFix)
        val screen = context.resources.displayMetrics
        // As large as on the deck: see DrivingScreen.
        val unit = minOf(screen.widthPixels, screen.heightPixels) / 800f
        CompositionLocalProvider(LocalDensity provides Density(unit, fontScale = 1f)) {
            MapButtons(
                now.sun.light, hasPosition = outlook(state, silent = false).fix != null,
                knob = radio?.let(::knobOf) ?: knobOf(music), ::goHome,
                turnKnob = if (radio != null) ::toggleRadio else ::toggleMusic,
            )
        }
    }

    private fun goHome() = context.startActivity(
        Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    /** Without an answer it only says so. Guidance may be running, so the map stays in front. */
    private fun toggleMusic() {
        if (sound.music.music.value.starting) return
        starting = scope.launch { if (!sound.toggleMusic()) say(R.string.music_nothing_over_map) }
    }

    /** An app that takes no keys is opened, as there is no other way to switch it off. The driver has tapped on that sign. */
    private fun toggleRadio() {
        val radio = sound.radio.radio.value
        if (radio == null || radio.starting) return
        if (radio.reach == Reach.OPEN) {
            val page = sound.radio.chosen?.let(context.packageManager::getLaunchIntentForPackage)
            if (page != null) context.startActivity(page) else say(R.string.cannot_open_app)
            return
        }
        starting = scope.launch { if (!sound.toggleRadio()) say(R.string.radio_not_started_over_map) }
    }

    private fun say(text: Int) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    /** What an activity is for its own views: Compose runs as long as this lives. */
    private class Owner : SavedStateRegistryOwner {
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle = LifecycleRegistry(this)
        override val savedStateRegistry get() = saved.savedStateRegistry

        init {
            saved.performRestore(null)
            lifecycle.currentState = Lifecycle.State.RESUMED
        }

        fun end() {
            lifecycle.currentState = Lifecycle.State.DESTROYED
        }
    }
}
