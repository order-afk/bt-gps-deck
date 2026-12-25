package app.btgpsdeck.deck.link

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import app.btgpsdeck.core.SERVICE_ID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class RfcommTransportTest {
    private val phone: BluetoothDevice =
        BluetoothAdapter.getDefaultAdapter().getRemoteDevice("AA:BB:CC:DD:EE:FF")
    private val socket: BluetoothSocket = phone.createRfcommSocketToServiceRecord(SERVICE_ID)

    @Test
    fun `phone that is not paired is never called`() {
        shadowOf(phone).setBondState(BluetoothDevice.BOND_NONE)
        assertThrows(IOException::class.java) { RfcommTransport(phone).open() }
    }

    @Test
    fun `bytes from the phone are read`() = runBlocking {
        val connection = RfcommConnection(socket)
        connection.connect()
        shadowOf(socket).inputStreamFeeder.write(byteArrayOf(1, 2, 3))
        shadowOf(socket).inputStreamFeeder.flush()
        val buffer = ByteArray(10)
        assertEquals(3, connection.read(buffer))
        assertArrayEquals(byteArrayOf(1, 2, 3), buffer.copyOf(3))
    }

    @Test
    fun `read without an answer can be given up, which closes the socket`() = runBlocking {
        val connection = RfcommConnection(socket)
        connection.connect()
        assertTrue(socket.isConnected)
        assertNull(withTimeoutOrNull(100) { connection.read(ByteArray(10)) })
        assertFalse(socket.isConnected)
    }
}
