package app.btgpsdeck.phone

import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.os.ParcelUuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowBluetoothAdapter
import org.robolectric.shadows.ShadowBluetoothServerSocket
import java.io.IOException
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ListeningAdapter::class])
class RfcommListenerTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val adapter: BluetoothAdapter = app.getSystemService(BluetoothManager::class.java).adapter
    private val tablet = adapter.getRemoteDevice("AA:BB:CC:DD:EE:01")
    private val headphones = adapter.getRemoteDevice("AA:BB:CC:DD:EE:02")
    private val listener = RfcommListener(adapter, isChosen = { it == tablet.address })

    @Test
    fun `other paired devices are turned away, the chosen tablet gets through`() = runBlocking(Dispatchers.Default) {
        val call = async { listener.accept() }
        val stranger = shadowOf(ListeningAdapter.server()).deviceConnected(headphones)
        val socket = shadowOf(ListeningAdapter.server()).deviceConnected(tablet)
        val connection = withTimeout(5000) { call.await() }
        assertFalse("the stranger is still connected", stranger.isConnected)
        assertTrue(socket.isConnected)

        connection.write(byteArrayOf(1, 2, 3))
        val received = ByteArray(3)
        shadowOf(socket).outputStreamSink.read(received)
        assertArrayEquals(byteArrayOf(1, 2, 3), received)

        listener.close()
        assertFalse(socket.isConnected)
    }

    @Test
    fun `waiting for a call ends when the listener is closed`() = runBlocking(Dispatchers.Default) {
        assertNull(withTimeoutOrNull(300) { listener.accept() })
        assertThrows(IOException::class.java) { runBlocking { listener.accept() } }
        Unit
    }
}

/** Keeps the server socket, so that a test can let a device connect to it. */
@Implements(BluetoothAdapter::class)
class ListeningAdapter : ShadowBluetoothAdapter() {
    @Suppress("DEPRECATION") // The only way to make one.
    @Implementation
    override fun listenUsingRfcommWithServiceRecord(name: String, uuid: UUID): BluetoothServerSocket =
        ShadowBluetoothServerSocket.newInstance(1, true, true, ParcelUuid(uuid)).also { opened = it }

    companion object {
        @Volatile
        private var opened: BluetoothServerSocket? = null

        fun server(): BluetoothServerSocket {
            while (opened == null) Thread.sleep(5)
            return opened!!
        }
    }
}
