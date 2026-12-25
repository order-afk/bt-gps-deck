package app.btgpsdeck.deck

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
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
        mutableState.value = mutableState.value.copy(sink = mockLocation)
        return START_STICKY
    }

    override fun onDestroy() {
        log("service ends")
        unregisterReceiver(events)
        scope.cancel()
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
        mutableState.value = bridge.state.value
        bridgeJob = scope.launch {
            launch {
                // The bridge knows about the mock location only after its first position.
                bridge.state.collect { mutableState.value = it.copy(sink = it.sink ?: mutableState.value.sink) }
            }
            bridge.run()
        }
    }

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
                    when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                        BluetoothAdapter.STATE_ON -> {
                            log("Bluetooth on")
                            bridge?.onBluetoothOn()
                        }
                        BluetoothAdapter.STATE_OFF -> log("Bluetooth off")
                    }
                    return
                }
            }
            log("power: $plugged, screen: $screenOn")
            checkDriveEnd()
        }
    }

    private fun notification(): Notification {
        val channel = NotificationChannel(
            CHANNEL_ID, getString(R.string.channel_bridge), NotificationManager.IMPORTANCE_LOW,
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(getString(R.string.notification_bridge))
            .setContentIntent(open)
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
