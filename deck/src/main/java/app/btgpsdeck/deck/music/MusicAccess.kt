package app.btgpsdeck.deck.music

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService

/**
 * Android ties the names of songs to the access to notifications, and that to a service like this one. The deck does not
 * want the notifications, so the service leaves at once. The access stays, as Android asks for the user's grant and not
 * for a connected service. Nothing keeps running for it either.
 */
class MusicAccess : NotificationListenerService() {
    override fun onListenerConnected() = requestUnbind()

    internal companion object {
        fun component(context: Context) = ComponentName(context, MusicAccess::class.java)

        fun isGranted(context: Context): Boolean = context.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(component(context))
    }
}
