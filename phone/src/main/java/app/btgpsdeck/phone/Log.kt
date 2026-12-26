package app.btgpsdeck.phone

import android.content.Context
import android.util.Log
import app.btgpsdeck.core.EventLog
import java.io.File

/** For logcat, and for the log that can be shared from the screen. Call it from the main thread only. */
fun Context.log(event: String) {
    Log.i("BtGpsPhone", event)
    eventLog().add(event, System.currentTimeMillis())
}

fun Context.eventLog() = EventLog(File(filesDir, "events.txt"))
