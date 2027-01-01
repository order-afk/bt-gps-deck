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

/** Lowercase hex digits matching [Long.toString] with radix 16. */
private const val HEX = "0123456789abcdef"

private class EncoderScratch {
    val body = StringBuilder(MAX_LINE_LENGTH)
    val crc = CRC32()
}

object FrameEncoder {
    private val scratch = ThreadLocal.withInitial(::EncoderScratch)

    fun encode(frame: Frame): ByteArray {
        val local = scratch.get()
        val body = local.body
        body.setLength(0)
        body.append(VERSION).append(',')
        when (frame) {
            is Frame.Position -> {
                val fix = frame.fix
                body.append(POSITION).append(',').append(frame.seq).append(',').append(frame.sentAtMs)
                    .append(',').append(fix.latitude)
                    .append(',').append(fix.longitude)
                    .append(',')
                if (fix.altitudeM != null) body.append(fix.altitudeM)
                body.append(',')
                if (fix.speedMps != null) body.append(fix.speedMps)
                body.append(',')
                if (fix.bearingDeg != null) body.append(fix.bearingDeg)
                body.append(',').append(fix.accuracyM)
                    .append(',').append(fix.ageMs)
            }
            is Frame.Heartbeat -> {
                body.append(HEARTBEAT).append(',').append(frame.seq).append(',').append(frame.sentAtMs)
                    .append(',').append(frame.gps.name)
            }
        }
        val bodyLength = body.length
        val out = ByteArray(1 + bodyLength + CHECKSUM_LENGTH + 1)
        out[0] = LINE_BREAK
        for (i in 0 until bodyLength) {
            out[1 + i] = body[i].code.toByte()
        }
        val crc = local.crc
        crc.reset()
        crc.update(out, 1, bodyLength)
        val sum = crc.value
        val sumStart = 1 + bodyLength
        out[sumStart] = '*'.code.toByte()
        for (i in 0 until 8) {
            val nibble = ((sum ushr ((7 - i) * 4)) and 0xF).toInt()
            out[sumStart + 1 + i] = HEX[nibble].code.toByte()
        }
        out[out.lastIndex] = LINE_BREAK
        return out
    }
}

/** Turns a stream of bytes into frames, whatever the size of the pieces it arrives in. Not thread safe. */
class FrameDecoder {
    private val line = ByteArray(MAX_LINE_LENGTH)
    private val crc = CRC32()
    private val fieldStarts = IntArray(12)
    private val fieldEnds = IntArray(12)

    /** One more than fits means that the line is too long to be a frame. */
    private var lineLength = 0

    fun feed(bytes: ByteArray, length: Int = bytes.size): List<Frame> {
        var frames: MutableList<Frame>? = null
        for (i in 0 until length) {
            when {
                bytes[i] == LINE_BREAK -> {
                    if (lineLength <= MAX_LINE_LENGTH) {
                        parse(lineLength)?.let {
                            if (frames == null) frames = mutableListOf()
                            frames.add(it)
                        }
                    }
                    lineLength = 0
                }
                lineLength < MAX_LINE_LENGTH -> line[lineLength++] = bytes[i]
                else -> lineLength = MAX_LINE_LENGTH + 1
            }
        }
        return frames ?: emptyList()
    }

    private fun parse(length: Int): Frame? {
        val bodyLength = length - CHECKSUM_LENGTH
        if (bodyLength <= 0) return null
        if (!checksumMatches(bodyLength)) return null
        var count = 0
        var start = 0
        for (i in 0..bodyLength) {
            if (i == bodyLength || line[i] == ','.code.toByte()) {
                if (count >= fieldStarts.size) return null
                fieldStarts[count] = start
                fieldEnds[count] = i
                count++
                start = i + 1
            }
        }
        if (count < 2 || !fieldEquals(0, VERSION)) return null
        return when {
            count == 11 && fieldEquals(1, POSITION) -> parsePosition()
            count == 5 && fieldEquals(1, HEARTBEAT) -> parseHeartbeat()
            else -> null
        }
    }

    private fun checksumMatches(bodyLength: Int): Boolean {
        if (line[bodyLength] != '*'.code.toByte()) return false
        crc.reset()
        crc.update(line, 0, bodyLength)
        val sum = crc.value
        for (i in 0 until 8) {
            val nibble = ((sum ushr ((7 - i) * 4)) and 0xF).toInt()
            if (line[bodyLength + 1 + i] != HEX[nibble].code.toByte()) return false
        }
        return true
    }

    private fun fieldEquals(index: Int, expected: String): Boolean {
        val start = fieldStarts[index]
        val len = fieldEnds[index] - start
        if (len != expected.length) return false
        for (i in 0 until len) {
            if (line[start + i] != expected[i].code.toByte()) return false
        }
        return true
    }

    private fun fieldString(index: Int): String =
        String(line, fieldStarts[index], fieldEnds[index] - fieldStarts[index], Charsets.ISO_8859_1)

    private fun fieldLong(index: Int): Long? {
        val start = fieldStarts[index]
        val end = fieldEnds[index]
        if (start == end) return null
        return fieldString(index).toLongOrNull()
    }

    private fun fieldDouble(index: Int): Double? {
        val start = fieldStarts[index]
        val end = fieldEnds[index]
        if (start == end) return null
        return fieldString(index).toDoubleOrNull()
    }

    private fun fieldFloat(index: Int): Float? {
        val start = fieldStarts[index]
        val end = fieldEnds[index]
        if (start == end) return null
        return fieldString(index).toFloatOrNull()
    }

    /** The checksum only proves that this is what the phone sent, not that it makes sense. */
    private fun parsePosition(): Frame.Position? {
        val fix = Fix(
            latitude = fieldDouble(4) ?: return null,
            longitude = fieldDouble(5) ?: return null,
            altitudeM = fieldDouble(6)?.takeIf(Double::isFinite),
            speedMps = fieldFloat(7)?.takeIf { it.isFinite() && it >= 0 },
            bearingDeg = fieldFloat(8)?.takeIf { it in 0f..360f },
            accuracyM = fieldFloat(9) ?: return null,
            ageMs = fieldLong(10) ?: return null,
        )
        val possible = fix.latitude in -90.0..90.0 && fix.longitude in -180.0..180.0 &&
            fix.accuracyM.isFinite() && fix.accuracyM >= 0 && fix.ageMs >= 0
        if (!possible) return null
        return Frame.Position(parseSeq() ?: return null, parseSentAt() ?: return null, fix)
    }

    private fun parseHeartbeat(): Frame.Heartbeat? {
        val gps = GpsState.entries.find { fieldEquals(4, it.name) } ?: return null
        return Frame.Heartbeat(parseSeq() ?: return null, parseSentAt() ?: return null, gps)
    }

    private fun parseSeq(): Long? = fieldLong(2)

    private fun parseSentAt(): Long? = fieldLong(3)?.takeIf { it in 0..MAX_UPTIME_MS }
}
