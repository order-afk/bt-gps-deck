package app.btgpsdeck.deck.music

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.browse.MediaBrowser
import android.media.session.MediaSession
import android.service.media.MediaBrowserService
import android.view.KeyEvent
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Brings a player to life that may not be running. */
internal interface PlayerWaker {
    /** Null: the app does not offer a session, or refuses. Otherwise it stays connected until [release]. */
    suspend fun connect(packageName: String): MediaSession.Token?

    /** Sends the key to an app that is not running. False: it does not listen for one. */
    fun knock(packageName: String, key: KeyEvent): Boolean

    fun release()
}

/** [connect] is the way of a car, and [knock] that of a headset. */
internal class AndroidPlayerWaker(private val context: Context) : PlayerWaker {
    private var browser: MediaBrowser? = null

    override suspend fun connect(packageName: String): MediaSession.Token? {
        release()
        val offer = Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(packageName)
        val service = context.packageManager.queryIntentServices(offer, 0).firstOrNull()?.serviceInfo ?: return null
        return suspendCancellableCoroutine { answer ->
            val callback = object : MediaBrowser.ConnectionCallback() {
                override fun onConnected() {
                    if (answer.isActive) answer.resume(browser?.sessionToken)
                }

                override fun onConnectionFailed() {
                    if (answer.isActive) answer.resume(null)
                }
            }
            browser = MediaBrowser(context, ComponentName(service.packageName, service.name), callback, null)
                .apply { connect() }
        }
    }

    override fun knock(packageName: String, key: KeyEvent): Boolean {
        val event = Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(packageName)
        val receiver = context.packageManager.queryBroadcastReceivers(event, 0).firstOrNull()?.activityInfo ?: return false
        event.setComponent(ComponentName(receiver.packageName, receiver.name)).putExtra(Intent.EXTRA_KEY_EVENT, key)
        context.sendBroadcast(event)
        return true
    }

    /** A player that plays goes on without this connection. */
    override fun release() {
        browser?.disconnect()
        browser = null
    }
}
