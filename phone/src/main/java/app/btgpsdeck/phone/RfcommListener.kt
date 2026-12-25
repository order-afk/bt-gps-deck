package app.btgpsdeck.phone

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import app.btgpsdeck.core.SERVICE_ID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.Closeable
import java.io.IOException

/** Offers the bridge service over secure RFCOMM, but only to tablets that [isChosen] knows by their address. */
@SuppressLint("MissingPermission") // Without it the calls throw a SecurityException, which the sender handles.
class RfcommListener(
    private val adapter: BluetoothAdapter,
    private val isChosen: (address: String) -> Boolean,
) : TabletListener {
    private var server: BluetoothServerSocket? = null
    private var accepted: BluetoothSocket? = null
    private var closed = false

    override suspend fun accept(): TabletConnection = blocking(this) {
        val server = listen()
        var socket = server.accept()
        while (!isChosen(socket.remoteDevice.address)) {
            socket.closeQuietly()
            socket = server.accept()
        }
        RfcommTablet(keep(socket))
    }

    /** Accept runs on another thread, so the end may come before the socket exists. It must not stay open then. */
    @Synchronized
    private fun listen(): BluetoothServerSocket {
        if (closed) throw IOException("closed")
        return server ?: adapter.listenUsingRfcommWithServiceRecord("bt-gps-deck", SERVICE_ID).also { server = it }
    }

    @Synchronized
    private fun keep(socket: BluetoothSocket): BluetoothSocket {
        accepted = socket
        if (closed) {
            socket.closeQuietly()
            throw IOException("closed")
        }
        return socket
    }

    @Synchronized
    override fun close() {
        closed = true
        server?.closeQuietly()
        accepted?.closeQuietly()
    }
}

class RfcommTablet(private val socket: BluetoothSocket) : TabletConnection {
    override suspend fun write(bytes: ByteArray) = blocking(this) { socket.outputStream.write(bytes) }

    /** The tablet has nothing to say, so a read ends only with the connection. */
    override suspend fun awaitClosed() = blocking(this) {
        val input = socket.inputStream
        while (input.read() >= 0) {
            // Whatever it says, it is still there.
        }
    }

    override fun close() = socket.closeQuietly()
}

/** Runs a socket [call] on another thread. It can only be ended from outside, by closing its socket. */
private suspend fun <T> blocking(socket: Closeable, call: () -> T): T = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { socket.close() }
    Dispatchers.IO.asExecutor().execute { continuation.resumeWith(runCatching(call)) }
}

private fun Closeable.closeQuietly() {
    try {
        close()
    } catch (_: IOException) {
        // There is nothing left to do with it.
    }
}
