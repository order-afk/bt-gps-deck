package app.btgpsdeck.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneId

class EventLogTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val istanbul = ZoneId.of("Europe/Istanbul")

    /** 2026-12-26 14:03:05.120 in Istanbul. */
    private val nowMs = 1_798_282_985_120

    @Test
    fun `events are kept with their time, also by a new process`() {
        val file = File(folder.root, "events.txt")
        EventLog(file, istanbul).add("connected", nowMs)
        EventLog(file, istanbul).add("signal: LIVE -> LOST", nowMs + 1000)
        assertEquals(
            "2026-12-26 14:03:05.120 connected\n2026-12-26 14:03:06.120 signal: LIVE -> LOST\n",
            EventLog(file, istanbul).read(),
        )
    }

    @Test
    fun `old events make room for new ones`() {
        val file = File(folder.root, "events.txt")
        val log = EventLog(file, istanbul)
        repeat(5000) { log.add("event $it", nowMs) }
        log.flush()
        assertTrue("${file.length()} bytes", file.length() <= 64 * 1024)
        val lines = log.read().trim().lines()
        assertTrue(lines.size > 500)
        assertEquals("2026-12-26 14:03:05.120 event 4999", lines.last())
        assertEquals("only whole lines", emptyList<String>(), lines.filterNot { it.startsWith("2026-12-26 ") })
    }

    @Test
    fun `concurrent reads during rotation never return corrupt or empty data`() {
        val file = File(folder.root, "events.txt")
        val log = EventLog(file, istanbul)
        log.add("seed", nowMs)
        log.flush()
        repeat(200) { i ->
            log.add("event $i " + "x".repeat(400), nowMs)
            val content = log.read()
            assertTrue("read $i must not be empty", content.isNotEmpty())
            val lines = content.trim().lines()
            assertEquals("only whole lines on read $i", emptyList<String>(), lines.filterNot { it.startsWith("2026-12-26 ") })
            assertEquals("2026-12-26 14:03:05.120 event $i " + "x".repeat(400), lines.last())
        }
    }

    @Test
    fun `single event larger than 64 KB written to a new file succeeds safely`() {
        val file = File(folder.root, "events.txt")
        val log = EventLog(file, istanbul)
        val big = "b".repeat(70 * 1024)
        log.add(big, nowMs)
        val content = log.read()
        assertEquals("2026-12-26 14:03:05.120 $big\n", content)
    }

    @Test
    fun `log that cannot be written stops nothing`() {
        val log = EventLog(folder.root, istanbul) // A folder, not a file.
        log.add("connected", nowMs)
        assertEquals("", log.read())
    }

    @Test
    fun `lines are written in the order of the calls, off the calling thread`() {
        val file = File(folder.root, "events.txt")
        val writing = mutableListOf<Thread>()
        val log = EventLog(file, istanbul, java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it).also(writing::add) })
        repeat(200) { log.add("event $it", nowMs) }
        assertEquals((0 until 200).map { "2026-12-26 14:03:05.120 event $it" }, log.read().trim().lines())
        assertTrue(writing.none { it === Thread.currentThread() })
    }

    @Test
    fun `an executor that runs in place is written at once`() {
        val file = File(folder.root, "events.txt")
        EventLog(file, istanbul, { it.run() }).add("connected", nowMs)
        assertEquals("2026-12-26 14:03:05.120 connected\n", file.readText())
    }
}
