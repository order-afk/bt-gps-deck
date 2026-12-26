package app.btgpsdeck.deck.replay

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import app.btgpsdeck.deck.DeckLinkService
import app.btgpsdeck.deck.MainActivity
import app.btgpsdeck.deck.R
import app.btgpsdeck.deck.link.PositionSource
import java.io.File

/**
 * Only in debug builds and only from adb, so that nobody starts it in the car by mistake:
 * `adb shell am start -n app.btgpsdeck.deck/.replay.ReplayActivity`. It lasts until the app is stopped. A `drive.csv`
 * in the app's external files folder is played instead of the bundled one.
 */
class ReplayActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val own = File(getExternalFilesDir(null), "drive.csv")
        val stream = if (own.canRead()) own.inputStream() else assets.open("drive.csv")
        val transport = ReplayTransport(stream.bufferedReader().use { it.readLines() }, SystemClock::elapsedRealtime)
        val name = getString(R.string.replay_name)
        DeckLinkService.findSource = { PositionSource("replay", name, transport, needsBluetooth = false) }
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
