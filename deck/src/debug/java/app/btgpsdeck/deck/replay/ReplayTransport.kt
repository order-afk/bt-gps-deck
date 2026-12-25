package app.btgpsdeck.deck.replay

import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.Frame
import app.btgpsdeck.core.FrameEncoder
import app.btgpsdeck.core.GpsState
import app.btgpsdeck.deck.link.PhoneConnection
import app.btgpsdeck.deck.link.PhoneTransport
import kotlinx.coroutines.delay

/**
 * Plays a recorded drive as if a phone sent it, in real time and through the real frame format. The format of the
 * lines is explained in `drive.csv`. The connection ends with the drive, so the bridge calls again and it starts over.
 */
class ReplayTransport(lines: List<String>, private val elapsedMs: () -> Long) : PhoneTransport {
    private class Moment(val atMs: Long, val fix: Fix?, val gps: GpsState)

    private val drive = lines.filterNot { it.isBlank() || it.startsWith("#") }.map(::parse)

    override fun open() = object : PhoneConnection {
        private val startedAtMs = elapsedMs()
        private var next = 0
        private var seq = 0L

        override suspend fun connect() = Unit

        override suspend fun read(buffer: ByteArray): Int {
            val moment = drive.getOrNull(next++) ?: return -1
            delay(startedAtMs + moment.atMs - elapsedMs())
            val nowMs = elapsedMs()
            var bytes = FrameEncoder.encode(Frame.Heartbeat(seq++, nowMs, moment.gps))
            if (moment.fix != null) bytes += FrameEncoder.encode(Frame.Position(seq++, nowMs, moment.fix))
            bytes.copyInto(buffer)
            return bytes.size
        }

        override fun close() = Unit
    }

    private fun parse(line: String): Moment {
        val fields = line.split(',').map(String::trim)
        val atMs = fields[0].toLong()
        if (fields.size == 2) return Moment(atMs, null, GpsState.valueOf(fields[1]))
        val fix = Fix(
            latitude = fields[1].toDouble(),
            longitude = fields[2].toDouble(),
            altitudeM = fields[3].toDoubleOrNull(),
            speedMps = fields[4].toFloatOrNull(),
            bearingDeg = fields[5].toFloatOrNull(),
            accuracyM = fields[6].toFloat(),
            ageMs = 0,
        )
        return Moment(atMs, fix, GpsState.FIXED)
    }
}
