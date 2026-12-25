package app.btgpsdeck.core

import java.util.zip.CRC32

/*
 * A frame is one line of ASCII text. A missing value is an empty field.
 *
 *   BG2,P,<seq>,<sent at ms>,<latitude>,<longitude>,<altitude>,<speed>,<bearing>,<accuracy>,<age ms>*<crc32>
 *   BG2,H,<seq>,<sent at ms>,<gps state>*<crc32>
 *
 * There is a line break on both sides, so a damaged or cut off frame can never take the next one with it.
 * "BG2" is the format version. The checksum covers everything before the "*".
 */
private const val VERSION = "BG2"
private const val POSITION = "P"
private const val HEARTBEAT = "H"
private const val LINE_BREAK = '\n'.code.toByte()

/** "*" and eight hex digits. */
private const val CHECKSUM_LENGTH = 9

/** The longest possible frame is under 200 bytes. */
private const val MAX_LINE_LENGTH = 256

/** 139 years. An uptime above it is nonsense, and a sum with it could overflow. */
private const val MAX_UPTIME_MS = 1L shl 42

object FrameEncoder {
    fun encode(frame: Frame): ByteArray {
        val type = if (frame is Frame.Position) POSITION else HEARTBEAT
        val content = when (frame) {
            is Frame.Position -> with(frame.fix) {
                listOf(latitude, longitude, altitudeM, speedMps, bearingDeg, accuracyM, ageMs)
            }
            is Frame.Heartbeat -> listOf(frame.gps.name)
        }
        val fields = listOf(type, frame.seq, frame.sentAtMs) + content
        val body = fields.joinToString(",", prefix = "$VERSION,") { it?.toString().orEmpty() }
        return "\n$body${checksum(body.encodeToByteArray())}\n".encodeToByteArray()
    }
}

/** Turns a stream of bytes into frames, whatever the size of the pieces it arrives in. Not thread safe. */
class FrameDecoder {
    private val line = ByteArray(MAX_LINE_LENGTH)

    /** One more than fits means that the line is too long to be a frame. */
    private var lineLength = 0

    fun feed(bytes: ByteArray, length: Int = bytes.size): List<Frame> {
        val frames = mutableListOf<Frame>()
        for (i in 0 until length) {
            when {
                bytes[i] == LINE_BREAK -> {
                    if (lineLength <= MAX_LINE_LENGTH) parse(line, lineLength)?.let(frames::add)
                    lineLength = 0
                }
                lineLength < MAX_LINE_LENGTH -> line[lineLength++] = bytes[i]
                else -> lineLength = MAX_LINE_LENGTH + 1
            }
        }
        return frames
    }
}

private fun parse(line: ByteArray, length: Int): Frame? {
    val bodyLength = length - CHECKSUM_LENGTH
    if (bodyLength <= 0) return null
    if (String(line, bodyLength, CHECKSUM_LENGTH, Charsets.ISO_8859_1) != checksum(line, bodyLength)) return null
    val fields = String(line, 0, bodyLength, Charsets.ISO_8859_1).split(',')
    if (fields.size < 2 || fields[0] != VERSION) return null
    return when {
        fields[1] == POSITION && fields.size == 11 -> parsePosition(fields)
        fields[1] == HEARTBEAT && fields.size == 5 -> parseHeartbeat(fields)
        else -> null
    }
}

/** The checksum only proves that this is what the phone sent, not that it makes sense. */
private fun parsePosition(fields: List<String>): Frame.Position? {
    val fix = Fix(
        latitude = fields[4].toDoubleOrNull() ?: return null,
        longitude = fields[5].toDoubleOrNull() ?: return null,
        altitudeM = fields[6].toDoubleOrNull()?.takeIf(Double::isFinite),
        speedMps = fields[7].toFloatOrNull()?.takeIf { it.isFinite() && it >= 0 },
        bearingDeg = fields[8].toFloatOrNull()?.takeIf { it in 0f..360f },
        accuracyM = fields[9].toFloatOrNull() ?: return null,
        ageMs = fields[10].toLongOrNull() ?: return null,
    )
    val possible = fix.latitude in -90.0..90.0 && fix.longitude in -180.0..180.0 &&
        fix.accuracyM.isFinite() && fix.accuracyM >= 0 && fix.ageMs >= 0
    if (!possible) return null
    return Frame.Position(parseSeq(fields) ?: return null, parseSentAt(fields) ?: return null, fix)
}

private fun parseHeartbeat(fields: List<String>): Frame.Heartbeat? {
    val gps = GpsState.entries.find { it.name == fields[4] } ?: return null
    return Frame.Heartbeat(parseSeq(fields) ?: return null, parseSentAt(fields) ?: return null, gps)
}

private fun parseSeq(fields: List<String>): Long? = fields[2].toLongOrNull()

private fun parseSentAt(fields: List<String>): Long? = fields[3].toLongOrNull()?.takeIf { it in 0..MAX_UPTIME_MS }

private fun checksum(bytes: ByteArray, length: Int = bytes.size): String {
    val crc = CRC32().apply { update(bytes, 0, length) }.value
    return "*" + crc.toString(16).padStart(8, '0')
}
