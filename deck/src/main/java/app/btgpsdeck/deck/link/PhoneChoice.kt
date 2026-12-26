package app.btgpsdeck.deck.link

import android.bluetooth.BluetoothManager
import android.content.Context
import androidx.core.content.edit

/**
 * Where positions come from. The same [id] means that nothing has to be started again. Only a replay does not
 * [needsBluetooth].
 */
class PositionSource(
    val id: String,
    val name: String,
    val transport: PhoneTransport,
    val needsBluetooth: Boolean = true,
)

/** The one phone that the user picked. It stays picked until the user picks another one. */
class PhoneChoice(private val context: Context) {
    private val preferences = context.getSharedPreferences("phone", Context.MODE_PRIVATE)

    fun save(address: String, name: String) = preferences.edit {
        putString("address", address)
        putString("name", name)
    }

    /** Null: nothing picked yet, or the device has no Bluetooth. */
    fun load(): PositionSource? {
        val address = preferences.getString("address", null) ?: return null
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return null
        val name = preferences.getString("name", null) ?: address
        return PositionSource(address, name, RfcommTransport(adapter.getRemoteDevice(address)))
    }
}
