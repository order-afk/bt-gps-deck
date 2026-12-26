package app.btgpsdeck.deck

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
import android.location.LocationManager
import android.os.BatteryManager
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import app.btgpsdeck.deck.link.Bridge
import app.btgpsdeck.deck.link.DRIVE_END_DELAY_MS
import app.btgpsdeck.deck.link.DriveEnd
import app.btgpsdeck.deck.link.PhoneChoice
import app.btgpsdeck.deck.link.PositionSource
import app.btgpsdeck.deck.location.MockGpsSink
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val NOTIFICATION_ID = 1
private const val CHANNEL_ID = "bridge"
private const val ALERT_ID = 2
private const val ALERT_CHANNEL_ID = "alerts"

/** Longer than any drive. The service releases its wake lock itself; this is for the day when that has a bug. */
private const val WAKE_LOCK_LIMIT_MS = 12 * 60 * 60 * 1000L

/** Keeps the bridge running while the map is in front, and ends it when the drive is over. */
class DeckLinkService : Service() {
    private val scope = MainScope()
    private val driveEnd = DriveEnd()
    private val events = Events()
    private lateinit var wakeLock: PowerManager.WakeLock
    private lateinit var sink: MockGpsSink

    private var source: PositionSource? = null
    private var bridge: Bridge? = null
    private var bridgeJob: Job? = null
    private var endJob: Job? = null
    private var lastStartId = 0
    private var plugged = false
    private var screenOn = true
    private var mockLocationWorked = false

    /** Without this, a loss would show only with the next position. Android calls it on a thread of its own. */
    private val onMockLocationChoice = AppOpsManager.OnOpChangedListener { _, _ ->
        scope.launch { bridge?.onSink(sink.open()) }
    }

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, notification(), FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        log("service starts")
        val power = getSystemService(PowerManager::class.java)
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "btgpsdeck:bridge")
        wakeLock.acquire(WAKE_LOCK_LIMIT_MS)
        sink = MockGpsSink(getSystemService(LocationManager::class.java))
        screenOn = power.isInteractive
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        plugged = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        registerReceiver(events, events.filter)
        createAlertChannel()
        getSystemService(AppOpsManager::class.java)
            .startWatchingMode(AppOpsManager.OPSTR_MOCK_LOCATION, packageName, onMockLocationChoice)
    }

    /** Runs whenever the deck comes to the screen, and without an intent when the system restarts a killed service. */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        val wanted = findSource(this)
        if (wanted == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent != null) driveEnd.onOpened() else log("restarted by the system")
        checkDriveEnd()
        val mockLocation = sink.open()
        if (wanted.id != source?.id) startBridge(wanted)
        bridge?.let {
            it.onSink(mockLocation)
            it.onBluetooth(!wanted.needsBluetooth || isBluetoothOn())
            mutableState.value = it.state.value
        }
        return START_STICKY
    }

    override fun onDestroy() {
        log("service ends")
        unregisterReceiver(events)
        getSystemService(AppOpsManager::class.java).stopWatchingMode(onMockLocationChoice)
        scope.cancel()
        getSystemService(NotificationManager::class.java).cancel(ALERT_ID)
        sink.close()
        if (wakeLock.isHeld) wakeLock.release()
        mutableState.value = DeckState()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startBridge(wanted: PositionSource) {
        bridgeJob?.cancel()
        source = wanted
        val bridge = Bridge(wanted.name, wanted.transport, sink, SystemClock::elapsedRealtimeNanos, ::log)
        this.bridge = bridge
        bridgeJob = scope.launch {
            launch {
                bridge.state.collect {
                    mutableState.value = it
                    alertIfLost(it.sink)
                }
            }
            bridge.run()
        }
    }

    private fun isBluetoothOn() = getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true

    private fun checkDriveEnd() {
        if (!driveEnd.seemsOver(plugged, screenOn)) {
            endJob?.cancel()
            endJob = null
        } else if (endJob == null) {
            endJob = scope.launch {
                delay(DRIVE_END_DELAY_MS)
                log("the drive is over: no power")
                endJob = null
                // Not if the deck was opened in this very moment: onStartCommand is then about to run again.
                stopSelfResult(lastStartId)
            }
        }
    }

    private inner class Events : BroadcastReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }

        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> plugged = true
                Intent.ACTION_POWER_DISCONNECTED -> plugged = false
                Intent.ACTION_SCREEN_ON -> screenOn = true
                Intent.ACTION_SCREEN_OFF -> screenOn = false
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    // It counts as off from the first moment of turning off to the last one of turning on.
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (source?.needsBluetooth == true) bridge?.onBluetooth(state == BluetoothAdapter.STATE_ON)
                    return
                }
            }
            log("power: $plugged, screen: $screenOn")
            checkDriveEnd()
        }
    }

    /**
     * During a drive the map is in front, so a message in the deck alone would not be seen. A choice that was never
     * made is no alert: then the driver is still in the setup.
     */
    private fun alertIfLost(mockLocation: SinkResult?) {
        val notifications = getSystemService(NotificationManager::class.java)
        if (mockLocation == SinkResult.OK) {
            mockLocationWorked = true
            notifications.cancel(ALERT_ID)
        } else if (mockLocation == SinkResult.NOT_ALLOWED && mockLocationWorked) {
            mockLocationWorked = false
            val text = getString(R.string.alert_mock_lost_text)
            val alert = Notification.Builder(this, ALERT_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle(getString(R.string.alert_mock_lost))
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(openDeck(MainActivity.ACTION_SETUP))
                .build()
            notifications.notify(ALERT_ID, alert)
        }
    }

    /** High importance: with a sound, and on top of the map. */
    private fun createAlertChannel() = getSystemService(NotificationManager::class.java).createNotificationChannel(
        NotificationChannel(
            ALERT_CHANNEL_ID, getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_HIGH,
        ),
    )

    private fun openDeck(action: String? = null): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun notification(): Notification {
        val channel = NotificationChannel(
            CHANNEL_ID, getString(R.string.channel_bridge), NotificationManager.IMPORTANCE_LOW,
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(getString(R.string.notification_bridge))
            .setContentIntent(openDeck())
            .setOngoing(true)
            .build()
    }

    companion object {
        private val mutableState = MutableStateFlow(DeckState())
        val state: StateFlow<DeckState> = mutableState.asStateFlow()

        /** The chosen phone. The debug build's replay puts a recorded drive here. */
        internal var findSource: (Context) -> PositionSource? = { PhoneChoice(it).load() }

        /** Call it while the app is on screen. Starting it again is fine and also notices a newly chosen phone. */
        fun start(context: Context) {
            context.startForegroundService(Intent(context, DeckLinkService::class.java))
        }
    }
}
