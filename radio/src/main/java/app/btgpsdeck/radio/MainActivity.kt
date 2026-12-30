package app.btgpsdeck.radio

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.btgpsdeck.core.Maker
import app.btgpsdeck.core.OwnRadio
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException

/** What is heard, as the session tells it. */
internal data class Heard(val name: String? = null, val isOn: Boolean = false, val isHeard: Boolean = false, val trouble: String? = null)

/** For the time before the drive: search, add, sort and remove stations. The driver only sees them in the deck. */
class MainActivity : ComponentActivity() {
    private var results by mutableStateOf<Results>(Results.None)
    private var heard by mutableStateOf(Heard())
    private var searching: Job? = null
    private var connection: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val stations by favorites.stations.collectAsState()
            StationsScreen(
                stations, results, heard,
                StationActions(
                    search = ::search,
                    add = { if (!favorites.add(it)) Toast.makeText(this, R.string.add_full, Toast.LENGTH_LONG).show() },
                    remove = favorites::remove,
                    move = favorites::move,
                    play = { station -> command { it.setMediaItem(MediaItem.Builder().setMediaId(station.id).build()); it.play() } },
                    toggle = { command { if (it.playWhenReady) it.pause() else it.play() } },
                    shareLog = ::shareLog,
                    openSettings = ::openSettings,
                ),
            )
        }
    }

    override fun onStart() {
        super.onStart()
        command {}
    }

    /** The tablet has little memory, and the radio plays without a screen. */
    override fun onStop() {
        letGo()
        super.onStop()
        if (!isChangingConfigurations) finish()
    }

    private fun search(name: String) {
        searching?.cancel()
        results = Results.Searching
        searching = lifecycleScope.launch {
            results = try {
                Results.Found(browser.search(name))
            } catch (_: IOException) {
                Results.Failed
            }
        }
    }

    private fun letGo() {
        connection?.let(MediaController::releaseFuture)
        connection = null
    }

    /** Connects first if that is needed: a service that was not used for a while has ended. */
    private fun command(run: (MediaController) -> Unit) {
        val before = connection
        if (before != null && (!before.isDone || controllerOf(before)?.isConnected == true)) {
            before.addListener({ controllerOf(before)?.let(run) }, mainExecutor)
            return
        }
        letGo()
        val token = SessionToken(this, ComponentName(this, RadioService::class.java))
        val next = MediaController.Builder(this, token).setListener(object : MediaController.Listener {
            override fun onExtrasChanged(controller: MediaController, extras: Bundle) = look(controller)
            override fun onDisconnected(controller: MediaController) {
                heard = Heard()
            }
        }).buildAsync()
        connection = next
        next.addListener({
            val controller = controllerOf(next) ?: return@addListener
            controller.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = look(controller)
            })
            look(controller)
            run(controller)
        }, mainExecutor)
    }

    /** Null: it was let go, or the service refused. */
    private fun controllerOf(future: ListenableFuture<MediaController>): MediaController? = try {
        if (future.isDone) future.get() else null
    } catch (_: ExecutionException) {
        null
    } catch (_: CancellationException) {
        null
    }

    private fun look(controller: MediaController) {
        heard = Heard(
            controller.currentMediaItem?.mediaMetadata?.title?.toString(), controller.playWhenReady, controller.isPlaying,
            controller.sessionExtras.getString(OwnRadio.TROUBLE),
        )
    }

    private fun openSettings(maker: Maker) = startActivity(
        if (maker.onAppPage) Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        else Intent(Settings.ACTION_SETTINGS),
    )

    private fun shareLog() {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, eventLog().read())
        startActivity(Intent.createChooser(send, null))
    }

    internal companion object {
        /** Tests put a server of their own here. */
        var browser = RadioBrowser()
    }
}
