package app.btgpsdeck.deck.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import app.btgpsdeck.core.SERVICE_ID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException

/** Calls the bridge service of a paired [phone] over secure RFCOMM. */
@SuppressLint("MissingPermission") // Without it the calls throw a SecurityException, which the bridge handles.
class RfcommTransport(private val phone: BluetoothDevice) : PhoneTransport {
    override fun open(): PhoneConnection {
        // Calling a phone that is no longer paired would open a pairing dialog again and again.
        if (phone.bondState != BluetoothDevice.BOND_BONDED) throw IOException("not paired, or Bluetooth is off")
        return RfcommConnection(phone.createRfcommSocketToServiceRecord(SERVICE_ID))
    }
}

@SuppressLint("MissingPermission")
class RfcommConnection(private val socket: BluetoothSocket) : PhoneConnection {
    override suspend fun connect() = blocking { socket.connect() }

    override suspend fun read(buffer: ByteArray): Int = blocking { socket.inputStream.read(buffer) }

    override fun close() {
        try {
            socket.close()
        } catch (_: IOException) {
            // There is nothing left to do with it.
        }
    }

    /** A socket call can only be ended from outside, by closing the socket. */
    private suspend fun <T> blocking(call: () -> T): T = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { close() }
        Dispatchers.IO.asExecutor().execute { continuation.resumeWith(runCatching(call)) }
    }
}
