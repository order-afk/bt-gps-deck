package app.btgpsdeck.core

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class FrameCodecTest {
    private val full = Frame.Position(7, 90_000, fixAt(ageMs = 120))
    private val bare = Frame.Position(
        8,
        91_000,
        Fix(-33.8568, -151.2153, null, null, null, 12.5f, 0),
    )
    private val heartbeat = Frame.Heartbeat(9, 91_500, GpsState.FIXED)

    private fun decode(bytes: ByteArray) = FrameDecoder().feed(bytes)

    @Test
    fun `position with every field survives the round trip`() {
        assertEquals(listOf(full), decode(FrameEncoder.encode(full)))
    }

    @Test
    fun `position without optional fields keeps them missing`() {
        assertEquals(listOf(bare), decode(FrameEncoder.encode(bare)))
    }

    @Test
    fun `speed 0 at a red light is a measured value, not a missing one`() {
        val standing = Frame.Position(1, 0, fixAt(speedMps = 0f, bearingDeg = null))
        assertEquals(listOf(standing), decode(FrameEncoder.encode(standing)))
    }

    @Test
    fun `heartbeat survives the round trip in every gps state`() {
        for (gps in GpsState.entries) {
            val frame = Frame.Heartbeat(3, 1000, gps)
            assertEquals(listOf(frame), decode(FrameEncoder.encode(frame)))
        }
    }

    @Test
    fun `position with the longest possible numbers still fits`() {
        val frame = Frame.Position(
            Long.MAX_VALUE,
            1L shl 42,
            Fix(
                latitude = -1.2345678901234567E-300,
                longitude = -1.2345678901234567E-300,
                altitudeM = -1.2345678901234567E-300,
                speedMps = 1.17549435E-38f,
                bearingDeg = 1.17549435E-38f,
                accuracyM = 1.17549435E-38f,
                ageMs = Long.MAX_VALUE,
            ),
        )
        assertEquals(listOf(frame), decode(FrameEncoder.encode(frame)))
    }

    @Test
    fun `frame of another format version is ignored`() {
        val other = FrameEncoder.encode(heartbeat).decodeToString().replaceFirst("BG2", "BG1")
        val checked = other.trim().substringBeforeLast('*')
        assertEquals(emptyList<Frame>(), decode("\n${withChecksum(checked)}\n".encodeToByteArray()))
        // The same helper with the current version is accepted, so it was the version that was refused.
        val current = withChecksum(checked.replaceFirst("BG1", "BG2"))
        assertEquals(listOf(heartbeat), decode("\n$current\n".encodeToByteArray()))
    }

    @Test
    fun `line with a good checksum but no fields is ignored`() {
        for (body in listOf("BG2", "BG2,P", "BG2,H,1", "BG2,H,1,2", "BG2,X,1,2,3", ",")) {
            assertEquals(body, emptyList<Frame>(), decode("\n${withChecksum(body)}\n".encodeToByteArray()))
        }
    }

    @Test
    fun `chunking of the bytes does not matter`() {
        val frames = listOf(full, heartbeat, bare)
        val bytes = frames.map(FrameEncoder::encode).reduce(ByteArray::plus)

        assertEquals("all at once", frames, decode(bytes))

        val oneByOne = FrameDecoder()
        assertEquals("one at a time", frames, bytes.flatMap { oneByOne.feed(byteArrayOf(it)) })
    }

    @Test
    fun `only the given length of a reused buffer is read`() {
        val bytes = FrameEncoder.encode(heartbeat)
        val buffer = bytes + FrameEncoder.encode(full)
        assertEquals(listOf(heartbeat), FrameDecoder().feed(buffer, bytes.size))
    }

    @Test
    fun `any damaged byte costs that frame only`() {
        for (damaged in listOf(full, heartbeat)) {
            val good = FrameEncoder.encode(bare)
            val original = FrameEncoder.encode(damaged)
            for (index in original.indices) {
                for (flip in 1..255) {
                    val bytes = original.copyOf()
                    bytes[index] = (bytes[index].toInt() xor flip).toByte()
                    assertEquals("byte $index xor $flip", listOf(bare), decode(bytes + good))
                }
            }
        }
    }

    @Test
    fun `frame cut off by a drop costs that frame only`() {
        val original = FrameEncoder.encode(full)
        for (kept in 0 until original.lastIndex) {
            assertEquals(listOf(bare), decode(original.copyOf(kept) + FrameEncoder.encode(bare)))
        }
    }

    @Test
    fun `endless garbage neither grows memory nor blocks the next frame`() {
        val decoder = FrameDecoder()
        val garbage = Random(1).nextBytes(1 shl 20)
        for (i in garbage.indices) if (garbage[i] == '\n'.code.toByte()) garbage[i] = 0
        // Twice the 64 MB heap that this test runs with.
        repeat(128) { assertEquals(emptyList<Frame>(), decoder.feed(garbage)) }
        assertEquals(listOf(full), decoder.feed(FrameEncoder.encode(full)))
    }

    @Test
    fun `impossible values never become a position`() {
        val fix = full.fix
        val impossible = listOf(
            fix.copy(latitude = Double.NaN),
            fix.copy(latitude = 91.0),
            fix.copy(latitude = -91.0),
            fix.copy(longitude = Double.NaN),
            fix.copy(longitude = 181.0),
            fix.copy(longitude = -181.0),
            fix.copy(accuracyM = Float.NaN),
            fix.copy(accuracyM = -1f),
            fix.copy(accuracyM = Float.POSITIVE_INFINITY),
            fix.copy(ageMs = -1),
        )
        for (bad in impossible) {
            assertEquals("$bad", emptyList<Frame>(), decode(FrameEncoder.encode(Frame.Position(1, 0, bad))))
        }
    }

    @Test
    fun `frame with an impossible sending time is ignored`() {
        for (sentAtMs in listOf(-1, (1L shl 42) + 1, Long.MAX_VALUE)) {
            for (bad in listOf(full.copy(sentAtMs = sentAtMs), heartbeat.copy(sentAtMs = sentAtMs))) {
                assertEquals("$bad", emptyList<Frame>(), decode(FrameEncoder.encode(bad)))
            }
        }
    }

    @Test
    fun `impossible optional value is treated as missing`() {
        val sent = full.fix.copy(altitudeM = Double.NaN, speedMps = -1f, bearingDeg = 361f)
        val expected = full.fix.copy(altitudeM = null, speedMps = null, bearingDeg = null)
        assertEquals(
            listOf(Frame.Position(1, 0, expected)),
            decode(FrameEncoder.encode(Frame.Position(1, 0, sent))),
        )
    }

    @Test
    fun `encoded wire format matches exact BG2 ASCII and CRC32 specification`() {
        val posBody = "BG2,P,7,90000,${full.fix.latitude},${full.fix.longitude},${full.fix.altitudeM}," +
            "${full.fix.speedMps},${full.fix.bearingDeg},${full.fix.accuracyM},${full.fix.ageMs}"
        assertEquals("\n${withChecksum(posBody)}\n", FrameEncoder.encode(full).decodeToString())

        val bareBody = "BG2,P,8,91000,-33.8568,-151.2153,,,,12.5,0"
        assertEquals("\n${withChecksum(bareBody)}\n", FrameEncoder.encode(bare).decodeToString())

        val hbBody = "BG2,H,9,91500,FIXED"
        assertEquals("\n${withChecksum(hbBody)}\n", FrameEncoder.encode(heartbeat).decodeToString())
    }

    @Test
    fun `encoder is thread safe across concurrent callers`() {
        val failures = java.util.concurrent.CopyOnWriteArrayList<Throwable>()
        val threads = List(4) { id ->
            Thread {
                try {
                    val decoder = FrameDecoder()
                    repeat(500) { i ->
                        val frame = if (i % 2 == 0) {
                            full.copy(seq = id * 1000L + i)
                        } else {
                            heartbeat.copy(seq = id * 1000L + i)
                        }
                        assertEquals(listOf(frame), decoder.feed(FrameEncoder.encode(frame)))
                    }
                } catch (t: Throwable) {
                    failures += t
                }
            }
        }
        threads.forEach(Thread::start)
        threads.forEach(Thread::join)
        assertEquals(emptyList<Throwable>(), failures)
    }

    private fun withChecksum(body: String): String {
        val crc = java.util.zip.CRC32().apply { update(body.encodeToByteArray()) }.value
        return body + "*" + crc.toString(16).padStart(8, '0')
    }
}
