package app.btgpsdeck.phone

import android.bluetooth.BluetoothDevice
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.annotation.RequiresApi
import androidx.core.content.IntentCompat

/*
 * Two ways for the tablet's call to wake this app. Nobody knows in advance which one HyperOS lets through, so both are
 * used. Whichever comes first starts the service, and the other one changes nothing. The log says which one worked.
 */

/** Sent by Android whenever any Bluetooth device connects, also to an app that is not running. */
class BluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED) return
        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        if (device != null && Tablets(context).isChosen(device.address)) {
            SenderService.start(context, "Bluetooth connection")
        }
    }
}

/** Bound by Android while the chosen tablet is connected, which also makes it harder to kill this app. */
class TabletPresenceService : CompanionDeviceService() {
    @Deprecated("Android 15 and older call this one")
    override fun onDeviceAppeared(address: String) = SenderService.start(this, "companion device")

    @RequiresApi(36)
    override fun onDevicePresenceEvent(event: DevicePresenceEvent) {
        if (event.event == DevicePresenceEvent.EVENT_BT_CONNECTED) SenderService.start(this, "companion device event")
    }
}
