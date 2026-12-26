package app.btgpsdeck.phone

import android.companion.CompanionDeviceManager
import android.companion.DeviceNotAssociatedException
import android.companion.ObservingDevicePresenceRequest
import android.content.Context
import android.os.Build

/**
 * The tablet that the user picked. Android keeps it as a "companion device", which is also what lets this app start its
 * service from the background when that tablet connects.
 */
class Tablets(private val context: Context) {
    private val manager: CompanionDeviceManager? = context.getSystemService(CompanionDeviceManager::class.java)

    @Suppress("DEPRECATION") // The replacement needs API 33.
    fun chosen(): List<String> = manager?.associations.orEmpty()

    fun isChosen(address: String) = chosen().any { it.equals(address, ignoreCase = true) }

    /** Makes [address] the only tablet that may connect, and asks the system to wake this app when it does. */
    @Suppress("DEPRECATION")
    fun keepOnly(address: String) {
        for (other in chosen()) if (!other.equals(address, ignoreCase = true)) manager?.disassociate(other)
        watch()
    }

    /** Harmless to repeat. */
    fun watch() {
        val manager = manager ?: return
        try {
            if (Build.VERSION.SDK_INT >= 36) {
                for (tablet in manager.myAssociations) {
                    manager.startObservingDevicePresence(
                        ObservingDevicePresenceRequest.Builder().setAssociationId(tablet.id).build(),
                    )
                }
            } else {
                @Suppress("DEPRECATION")
                for (address in chosen()) manager.startObservingDevicePresence(address)
            }
        } catch (e: DeviceNotAssociatedException) {
            context.log("cannot watch for the tablet: $e")
        }
    }
}
