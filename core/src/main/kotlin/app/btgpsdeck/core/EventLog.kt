package app.btgpsdeck.core

import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.CountDownLatch

private const val MAX_BYTES = 64 * 1024

private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")

/** One thread for every log file, so that the lines are written in the order in which they were added. */
private val WRITER: Executor = Executors.newSingleThreadExecutor { task ->
    Thread(task, "event-log").apply { isDaemon = true }
}

/**
 * What the bridge did and when, kept in a file so that it survives a killed app. It is how a drop in the car can be
 * looked at afterwards. Never write a position into it.
 *
 * Adding returns at once: the file is written, and rotated, by [writer] in the order of the calls. [read] and [flush]
 * wait for what was added before them. Tests can pass an executor that runs in place.
 */
class EventLog(
    private val file: File,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val writer: Executor = WRITER,
) {
    fun add(event: String, nowMs: Long) {
        val line = "${TIME.format(Instant.ofEpochMilli(nowMs).atZone(zone))} $event\n"
        writer.execute { append(line) }
    }

    /** Returns when everything added so far is in the file. */
    fun flush() {
        val done = CountDownLatch(1)
        writer.execute { done.countDown() }
        done.await()
    }

    fun read(): String {
        val done = CountDownLatch(1)
        var text = ""
        writer.execute {
            try {
                text = try {
                    file.readText()
                } catch (_: IOException) {
                    ""
                }
            } finally {
                done.countDown()
            }
        }
        done.await()
        return text
    }

    private fun append(line: String) {
        try {
            val lineBytes = line.toByteArray(Charsets.UTF_8).size
            if (file.exists() && file.length() + lineBytes > MAX_BYTES) {
                file.writeText(file.readText().takeLast(MAX_BYTES / 2).substringAfter('\n', ""))
            }
            file.appendText(line)
        } catch (_: IOException) {
            // A full disk is no reason to stop the bridge.
        }
    }
}
