package app.btgpsdeck.radio

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.BaseRenderer
import androidx.media3.exoplayer.RendererCapabilities
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import kotlin.concurrent.thread

internal fun station(id: String, url: String = "http://$id.example/live") = Station(id, "Radyo $id", url, 128)

/** Forgets what an earlier test has saved, and starts with these. */
internal fun Context.keepOnly(vararg stations: Station) {
    for (old in favorites.stations.value) favorites.remove(old)
    for (station in stations) favorites.add(station)
    favorites.last = null
}

/** Every connection stays until the test ends it. */
internal class FakeStream : Stream {
    class Connection(val station: Station, val onSound: (Boolean) -> Unit) {
        val end = CompletableDeferred<Failure>()
        var isOpen = true
    }

    val connections = mutableListOf<Connection>()
    val open get() = connections.filter { it.isOpen }
    override var isMuted = false

    override suspend fun play(station: Station, onSound: (Boolean) -> Unit): Failure {
        val connection = Connection(station, onSound).also(connections::add)
        try {
            return connection.end.await()
        } finally {
            connection.isOpen = false
        }
    }
}

internal class FakeInternet : Internet {
    val network = MutableStateFlow<Long?>(1)
    var answers = true
    override fun networks() = network
    override suspend fun answersWithout(silent: Station) = answers
}

/** A server on this computer. [handle] gets the first lines of each request and may write for as long as it likes. */
internal class LocalServer(private val handle: (request: List<String>, OutputStream) -> Unit) : AutoCloseable {
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val open = mutableListOf<Socket>()
    val requests = mutableListOf<List<String>>()
    val url = "http://127.0.0.1:${socket.localPort}"

    init {
        thread(isDaemon = true) {
            try {
                while (true) serve(socket.accept())
            } catch (_: SocketException) {
                // Closed.
            }
        }
    }

    private fun serve(client: Socket) {
        synchronized(open) { open += client }
        thread(isDaemon = true) {
            try {
                val lines = client.getInputStream().bufferedReader().lineSequence().takeWhile { it.isNotEmpty() }.toList()
                synchronized(requests) { requests += lines }
                client.use { handle(lines, it.getOutputStream()) }
            } catch (_: SocketException) {
                // The player has hung up.
            }
        }
    }

    /** The network is gone in the middle of a stream. */
    fun cut() = synchronized(open) { open.forEach(Socket::close) }

    override fun close() {
        socket.close()
        cut()
    }
}

/** Silent MP3 without end: 128 kbit/s, 44.1 kHz, 417 bytes for 26 ms. */
internal fun OutputStream.sendMp3(frames: Int = Int.MAX_VALUE) {
    write("HTTP/1.1 200 OK\r\nContent-Type: audio/mpeg\r\nConnection: close\r\n\r\n".toByteArray())
    val frame = ByteArray(417).also { byteArrayOf(-1, -5, -112, 0).copyInto(it) }
    repeat(frames) {
        write(frame)
        if (it > 400) Thread.sleep(26)
    }
}

/** Takes sound at the pace of the clock, as a loudspeaker does. The JVM has none, and no decoder either. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class SilentRenderer : BaseRenderer(C.TRACK_TYPE_AUDIO) {
    private val buffer = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL)
    private var isReady = false
    private var isEnded = false
    private var takenUs = 0L

    override fun getName() = "SilentRenderer"
    override fun supportsFormat(format: Format): Int =
        RendererCapabilities.create(if (MimeTypes.isAudio(format.sampleMimeType)) C.FORMAT_HANDLED else C.FORMAT_UNSUPPORTED_TYPE)

    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        while (!isEnded && takenUs < positionUs + 200_000) {
            buffer.clear()
            // Otherwise it was the format, and there is more.
            when (readSource(formatHolder, buffer, 0)) {
                C.RESULT_BUFFER_READ -> if (buffer.isEndOfStream) isEnded = true else {
                    isReady = true
                    takenUs = buffer.timeUs
                }
                C.RESULT_NOTHING_READ -> {
                    isReady = takenUs > positionUs
                    return
                }
            }
        }
    }

    override fun onPositionReset(positionUs: Long, joining: Boolean, sampleStreamIsResetToKeyFrame: Boolean) {
        isEnded = false
        isReady = false
        takenUs = 0
    }

    override fun isReady() = isReady
    override fun isEnded() = isEnded
}
