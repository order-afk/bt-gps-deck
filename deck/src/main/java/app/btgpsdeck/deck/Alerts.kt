package app.btgpsdeck.deck

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

private const val CHANNEL_ID = "alerts"
private const val MOCK_LOST = 2
private const val SIGNAL_LOST = 3
private const val HEAT = 4
private const val PARKING = 5

/**
 * What the driver has to hear about while the map is in front and hides the deck. Each alert makes one sound when it
 * comes, and goes away by itself when its reason does.
 */
internal class Alerts(private val context: Context) {
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private var mockLocationWorked = false
    private var hadPosition = false

    init {
        // High importance: with a sound, and on top of the map.
        notifications.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID, context.getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_HIGH,
            ),
        )
        notifications.cancel(PARKING)
    }

    /** Another phone has no position to lose yet. */
    fun onNewPhone() {
        hadPosition = false
        notifications.cancel(SIGNAL_LOST)
    }

    fun onBridge(state: DeckState) {
        onMockLocation(state.sink)
        if (state.lastFix != null) {
            hadPosition = true
            notifications.cancel(SIGNAL_LOST)
        } else if (state.sink == SinkResult.NOT_ALLOWED) {
            hadPosition = false // The phone is not to blame, and the other alert says what is.
        } else if (hadPosition) {
            // Only a new position can be lost again, however often the connection comes and goes until then.
            hadPosition = false
            show(SIGNAL_LOST, R.string.alert_signal_lost, R.string.alert_signal_lost_text)
        }
    }

    /** A choice that was never made is no alert: then the driver is still in the setup. */
    private fun onMockLocation(result: SinkResult?) {
        if (result == SinkResult.OK) {
            mockLocationWorked = true
            notifications.cancel(MOCK_LOST)
        } else if (result == SinkResult.NOT_ALLOWED && mockLocationWorked) {
            mockLocationWorked = false
            show(MOCK_LOST, R.string.alert_mock_lost, R.string.alert_mock_lost_text, context.openDeck(MainActivity.ACTION_SETUP))
        }
    }

    /** Call it when the warning starts or ends, not with every temperature. */
    fun onHeat(hot: Boolean) {
        if (hot) show(HEAT, R.string.alert_heat, R.string.alert_heat_text) else notifications.cancel(HEAT)
    }

    fun onParking(remainingMs: Long) = show(PARKING, R.string.alert_parking, R.string.alert_parking_text) {
        val keepOn = PendingIntent.getForegroundService(
            context, 0, DeckLinkService.keepOnIntent(context), PendingIntent.FLAG_IMMUTABLE,
        )
        setUsesChronometer(true)
        setChronometerCountDown(true)
        setShowWhen(true)
        setWhen(System.currentTimeMillis() + remainingMs)
        addAction(Notification.Action.Builder(null, context.getString(R.string.keep_on), keepOn).build())
    }

    fun onParkingCancelled() = notifications.cancel(PARKING)

    /** Stays after the bridge has ended: the map may still be in front, and nothing there says that it stands still. */
    fun onParked() = show(PARKING, R.string.alert_parked, R.string.alert_parked_text) {
        setOnlyAlertOnce(true)
        setAutoCancel(true)
    }

    fun close() = listOf(MOCK_LOST, SIGNAL_LOST, HEAT).forEach(notifications::cancel)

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
