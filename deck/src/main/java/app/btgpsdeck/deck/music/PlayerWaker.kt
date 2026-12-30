package app.btgpsdeck.deck.music

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ServiceInfo
import android.media.browse.MediaBrowser
import android.media.browse.MediaBrowser.MediaItem
import android.media.session.MediaSession
import android.service.media.MediaBrowserService
import android.view.KeyEvent
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** What an app lets others do with it, as far as its manifest tells. */
internal data class Offer(val session: Boolean, val keys: Boolean)

/** One entry in the list of a radio app. The [id] is the app's own. */
internal data class Station(val id: String, val name: String)

/** Brings a player to life that may not be running. */
internal interface PlayerWaker {
    fun offerOf(packageName: String): Offer

    /** Null: the app does not offer a session, or refuses. Otherwise it stays connected until [release]. */
    suspend fun connect(packageName: String): MediaSession.Token?

    /** What the connected app offers to play, and again whenever that changes. Empty: nothing, or it does not tell. */
    fun stations(): Flow<List<Station>>

    /** Sends the key to an app that is not running. False: it does not listen for one. */
    fun knock(packageName: String, key: KeyEvent): Boolean

    fun release()
}

/** A driver finds nothing in a longer list, and the tablet has little memory. */
private const val MOST_STATIONS = 100
private const val MOST_FOLDERS = 10

private fun MediaItem.toStation(): Station? {
    val name = description.title?.toString()?.trim().orEmpty()
    val id = mediaId
    return if (isPlayable && id != null && name.isNotEmpty()) Station(id, name) else null
}

/** [connect] is the way of a car, and [knock] that of a headset. */
internal class AndroidPlayerWaker(private val context: Context) : PlayerWaker {
    private var browser: MediaBrowser? = null

    override fun offerOf(packageName: String) = Offer(serviceOf(packageName) != null, receiverOf(packageName) != null)

    private fun serviceOf(packageName: String): ServiceInfo? {
        val offer = Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(packageName)
        return context.packageManager.queryIntentServices(offer, 0).firstOrNull()?.serviceInfo
    }

    private fun receiverOf(packageName: String): ActivityInfo? {
        val event = Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(packageName)
        return context.packageManager.queryBroadcastReceivers(event, 0).firstOrNull()?.activityInfo
    }

    override suspend fun connect(packageName: String): MediaSession.Token? {
        release()
        val service = serviceOf(packageName) ?: return null
        return suspendCancellableCoroutine { answer ->
            answer.invokeOnCancellation { release() }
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

    override fun stations(): Flow<List<Station>> = callbackFlow {
        val browser = browser?.takeIf { it.isConnected }
        if (browser == null) {
            trySend(emptyList())
            awaitClose()
            return@callbackFlow
        }
        val root = browser.root
        // Many apps keep their stations in folders, like "Favorites". One level of them is opened, and shown as one list.
        val pages = linkedMapOf<String, List<MediaItem>>(root to emptyList())
        val answer = object : MediaBrowser.SubscriptionCallback() {
            override fun onChildrenLoaded(parentId: String, children: MutableList<MediaItem>) {
                pages[parentId] = children
                if (parentId == root) {
                    val folders = children.filter { it.isBrowsable && !it.isPlayable }.mapNotNull { it.mediaId }.take(MOST_FOLDERS)
                    for (folder in folders - pages.keys) {
                        pages[folder] = emptyList()
                        browser.subscribe(folder, this)
                    }
                }
                trySend(pages.values.flatten().mapNotNull { it.toStation() }.distinctBy { it.id }.take(MOST_STATIONS))
            }

            override fun onError(parentId: String) = onChildrenLoaded(parentId, mutableListOf())
        }
        browser.subscribe(root, answer)
        awaitClose { if (browser.isConnected) for (page in pages.keys) browser.unsubscribe(page, answer) }
    }

    override fun knock(packageName: String, key: KeyEvent): Boolean {
        val receiver = receiverOf(packageName) ?: return false
        val event = Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(ComponentName(receiver.packageName, receiver.name))
        context.sendBroadcast(event.putExtra(Intent.EXTRA_KEY_EVENT, key))
        return true
    }

    /** A player that plays goes on without this connection. */
    override fun release() {
        browser?.disconnect()
        browser = null
    }
}
