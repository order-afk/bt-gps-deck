package app.btgpsdeck.core

import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val MAX_BYTES = 64 * 1024

private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")

/**
 * What the bridge did and when, kept in a file so that it survives a killed app. It is how a drop in the car can be
 * looked at afterwards. Never write a position into it. Not thread safe.
 */
class EventLog(private val file: File, private val zone: ZoneId = ZoneId.systemDefault()) {
    fun add(event: String, nowMs: Long) {
        try {
            val line = "${TIME.format(Instant.ofEpochMilli(nowMs).atZone(zone))} $event\n"
            if (file.length() + line.length > MAX_BYTES) {
                file.writeText(file.readText().takeLast(MAX_BYTES / 2).substringAfter('\n'))
            }
            file.appendText(line)
        } catch (_: IOException) {
            // A full disk is no reason to stop the bridge.
        }
    }

    fun read(): String = try {
        file.readText()
    } catch (_: IOException) {
        ""
    }
}
