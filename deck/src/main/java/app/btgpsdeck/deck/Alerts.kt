package app.btgpsdeck.deck

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.content.edit

private const val CHANNEL_ID = "alerts"
private const val MOCK_LOST = 2
private const val SIGNAL_LOST = 3
private const val HEAT = 4
private const val PARKING = 5

/**
 * What the driver has to hear about while the map is in front and hides the deck. Each alert makes one sound when it
 * comes, and goes away by itself when its reason does.
 */
internal class Alerts(
    private val context: Context,
    private val cancelNotification: (NotificationManager, Int) -> Unit = NotificationManager::cancel,
) {
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private var mockLocationWorked = false
    private val preferences = context.getSharedPreferences("alerts", Context.MODE_PRIVATE)
    private var restarting = false

    // Assume signal/mock alerts may have survived a process kill so the first healthy state clears them once.
    private var signalLostShown = true
    private var mockLostShown = true
    private var heatShown = false
    private var parkingShown = false

    /** There is a position to lose. Kept in a file, as the map goes on when the system kills this app. */
    private var hadPosition = preferences.getBoolean("had_position", false)
        set(value) {
            if (value != field) preferences.edit { putBoolean("had_position", value) }
            field = value
        }

    init {
        // High importance: with a sound, and on top of the map.
        notifications.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID, context.getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_HIGH,
            ),
        )
        cancelNotification(notifications, PARKING)
        cancelNotification(notifications, HEAT) // Of a process that was killed. If it is still hot, the next reading says so.
    }

    /** The system has killed and restarted the app. The map is without positions, but the phone may answer soon. */
    fun onRestart() {
        restarting = true
    }

    /** The phone had its time to answer. */
    fun onRestartOver(state: DeckState) {
        restarting = false
        onBridge(state)
    }

    /** Another phone has no position to lose yet. */
    fun onNewPhone() {
        hadPosition = false
        cancelSignalLost()
    }

    fun onBridge(state: DeckState) {
        onSink(state.sink)
        if (state.lastFix != null) {
            hadPosition = true
            cancelSignalLost()
        } else if (state.sink != null && state.sink != SinkResult.OK) {
            hadPosition = false // The phone is not to blame, and the other alert says what is.
        } else if (hadPosition && !restarting) {
            // Only a new position can be lost again, however often the connection comes and goes until then.
            hadPosition = false
            signalLostShown = true
            show(SIGNAL_LOST, R.string.alert_signal_lost, R.string.alert_signal_lost_text)
        }
    }

    /** A choice that was never made is no alert: then the driver is still in the setup. */
    private fun onSink(result: SinkResult?) {
        if (result == SinkResult.OK) {
            mockLocationWorked = true
            cancelMockLost()
        } else if (result != null && mockLocationWorked) {
            mockLocationWorked = false
            mockLostShown = true
            val text =
                if (result == SinkResult.LOCATION_OFF) R.string.alert_location_off_text else R.string.alert_mock_lost_text
            show(MOCK_LOST, R.string.alert_mock_lost, text, context.openDeck(MainActivity.ACTION_SETUP))
        }
    }

    /** Call it when the warning starts or ends, not with every temperature. */
    fun onHeat(hot: Boolean) {
        if (hot) {
            heatShown = true
            show(HEAT, R.string.alert_heat, R.string.alert_heat_text)
        } else {
            cancelHeat()
        }
    }

    fun onParking(remainingMs: Long) {
        parkingShown = true
        show(PARKING, R.string.alert_parking, R.string.alert_parking_text) {
            val keepOn = PendingIntent.getForegroundService(
                context, 0, DeckLinkService.keepOnIntent(context), PendingIntent.FLAG_IMMUTABLE,
            )
            setUsesChronometer(true)
            setChronometerCountDown(true)
            setShowWhen(true)
            setWhen(System.currentTimeMillis() + remainingMs)
            addAction(Notification.Action.Builder(null, context.getString(R.string.keep_on), keepOn).build())
        }
    }

    fun onParkingCancelled() {
        if (!parkingShown) return
        parkingShown = false
        cancelNotification(notifications, PARKING)
    }

    /**
     * Stays after the bridge has ended: the map may still be in front, and nothing there says that it stands still.
     * [moved] makes a sound, because then the power failed on the road and guidance has just stopped.
     */
    fun onParked(moved: Boolean) {
        parkingShown = true
        show(PARKING, R.string.alert_parked, R.string.alert_parked_text) {
            setAutoCancel(true)
            // The way to keep one notification of a loud channel silent.
            if (!moved) setGroup("silent").setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)
        }
    }

    fun close() {
        hadPosition = false
        cancelMockLost()
        cancelSignalLost()
        cancelHeat()
    }

    private fun cancelSignalLost() {
        if (!signalLostShown) return
        signalLostShown = false
        cancelNotification(notifications, SIGNAL_LOST)
    }

    private fun cancelMockLost() {
        if (!mockLostShown) return
        mockLostShown = false
        cancelNotification(notifications, MOCK_LOST)
    }

    private fun cancelHeat() {
        if (!heatShown) return
        heatShown = false
        cancelNotification(notifications, HEAT)
    }

    private fun show(
        id: Int, title: Int, text: Int, open: PendingIntent = context.openDeck(), more: Notification.Builder.() -> Unit = {},
    ) {
        val alert = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(context.getString(title))
            .setContentText(context.getString(text))
            .setStyle(Notification.BigTextStyle().bigText(context.getString(text)))
            .setContentIntent(open)
            .apply(more)
            .build()
        notifications.notify(id, alert)
    }
}

internal fun Context.openDeck(action: String? = null): PendingIntent = PendingIntent.getActivity(
    this, 0, Intent(this, MainActivity::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE,
)
