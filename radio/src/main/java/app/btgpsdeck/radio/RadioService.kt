package app.btgpsdeck.radio

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult
import androidx.media3.session.SessionError
import app.btgpsdeck.core.OwnRadio
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

/** Within a minute nothing of a paused radio may be left. */
internal const val END_AFTER_MS = 45_000L

private const val ROOT = "favorites"

/**
 * Plays for the deck, for Android's own media controls and for the screen of this app. It needs no screen. While it is
 * connected to but does not play, it has no notification, no wake lock and no connection.
 */
@OptIn(UnstableApi::class)
class RadioService : MediaLibraryService() {
    private val scope = MainScope()
    private val browser = RadioBrowser()
    private var player: RadioPlayer? = null
    private var session: MediaLibrarySession? = null
    private var ending: Job? = null

    /** Being asked for the stations is no reason for a notification. */
    private var hasPlayed = false

    override fun onCreate() {
        super.onCreate()
        setForegroundServiceTimeoutMs(END_AFTER_MS)
        setListener(object : Listener {
            // The driver has started it from nowhere that counts as in front. It must not play without being allowed to.
            override fun onForegroundServiceStartNotAllowedException() {
                log("Android does not let it start in the background")
                player?.pause()
            }
        })
        scope.launch {
            favorites.stations.collect {
                player?.onFavorites()
                session?.notifyChildrenChanged(ROOT, it.size, null)
            }
        }
    }

    /** Somebody who was let in before may still hold on to the service after [end], so there can be more than one. */
    private fun open(): MediaLibrarySession {
        val player = RadioPlayer(this, favorites, scope, streamOf(this), internetOf(this))
        val screen = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val session = MediaLibrarySession.Builder(this, player, Library()).setSessionActivity(screen).build()
        player.onTrouble = { trouble ->
            session.setSessionExtras(Bundle().apply { if (trouble != null) putString(OwnRadio.TROUBLE, trouble.name) })
        }
        player.onHeard = { station ->
            scope.launch {
                try {
                    browser.countPlay(station)
                } catch (_: IOException) {
                    // It is only for the ranking of the list.
                }
            }
        }
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                log(if (playWhenReady) "on" else "off")
                if (playWhenReady) hasPlayed = true
                endLater(!playWhenReady)
            }
        })
        this.player = player
        this.session = session
        endLater(true)
        return session
    }

    private fun endLater(isWanted: Boolean) {
        ending?.cancel()
        ending = if (!isWanted) null else scope.launch {
            delay(END_AFTER_MS)
            end()
        }
    }

    /** The deck may still be connected, and Android keeps the service for it. The end of the session makes it let go. */
    private fun end() {
        pauseAllPlayersAndStopSelf()
        close()
    }

    private fun close() {
        session?.let {
            if (isSessionAdded(it)) removeSession(it)
            it.release()
        }
        player?.release()
        session = null
        player = null
        hasPlayed = false
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession = session ?: open()

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        if (hasPlayed || startInForegroundRequired) super.onUpdateNotification(session, startInForegroundRequired)
    }

    /** Media3 would also end it while it waits for the network. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (player?.playWhenReady != true) super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        close()
        scope.cancel()
        super.onDestroy()
    }

    private inner class Library : MediaLibrarySession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): ConnectionResult {
            // Trusted are the parts of Android, and apps that the user gave access to notifications.
            if (!controller.isTrusted && !isOurs(controller.uid)) return ConnectionResult.reject()
            return ConnectionResult.accept(
                ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS, ConnectionResult.DEFAULT_PLAYER_COMMANDS,
            )
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(LibraryResult.ofItem(root(), params))

        override fun onGetItem(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val item = if (mediaId == ROOT) root() else favorites.stations.value.find { it.id == mediaId }?.toItem()
            return Futures.immediateFuture(
                if (item != null) LibraryResult.ofItem(item, null) else LibraryResult.ofError(SessionError.ERROR_BAD_VALUE),
            )
        }

        override fun onGetChildren(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String,
            page: Int, pageSize: Int, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            if (parentId != ROOT) return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
            val stations = favorites.stations.value
            val from = (page.toLong() * pageSize).coerceIn(0, stations.size.toLong()).toInt()
            val items = stations.drop(from).take(pageSize).map { it.toItem() }
            return Futures.immediateFuture(LibraryResult.ofItemList(items, params))
        }

        /** The player only needs the id, and knows the address itself. */
        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(mediaItems)
    }

    private fun root(): MediaItem = MediaItem.Builder().setMediaId(ROOT).setMediaMetadata(
        MediaMetadata.Builder().setTitle(getString(R.string.favorites)).setIsPlayable(false).setIsBrowsable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS).build(),
    ).build()

    internal companion object {
        /** Tests put a stream without sound and a network of their own here. */
        var streamOf: (Context) -> Stream = { ExoStream(it) }
        var internetOf: (Context) -> Internet = { context -> AndroidInternet(context) { context.favorites.stations.value } }
    }
}

/**
 * This app or the deck. By the signature, as anybody can take a name while the deck is not installed. The system vouches for
 * the [uid]. The key of the debug builds is public, so with those it only keeps out apps that do not mean to get in.
 */
internal fun Context.isOurs(uid: Int): Boolean {
    if (uid == Process.myUid()) return true
    val names = packageManager.getPackagesForUid(uid).orEmpty()
    return OwnRadio.DECK_PACKAGE in names &&
        packageManager.checkSignatures(OwnRadio.DECK_PACKAGE, packageName) == PackageManager.SIGNATURE_MATCH
}
