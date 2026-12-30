package app.btgpsdeck.radio

import android.content.Context
import android.util.Log
import app.btgpsdeck.core.EventLog
import java.io.File

/** For logcat, and for the log that can be shared from the screen. Never what is played. Only for the main thread. */
internal fun Context.log(event: String) {
    Log.i("BtGpsRadio", event)
    eventLog().add(event, System.currentTimeMillis())
}

internal fun Context.eventLog() = EventLog(File(filesDir, "events.txt"))
