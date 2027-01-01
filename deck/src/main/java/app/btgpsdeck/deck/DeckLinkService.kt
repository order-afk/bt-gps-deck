package app.btgpsdeck.deck

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
import android.location.LocationManager
import android.os.BatteryManager
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import app.btgpsdeck.core.HeatPolicy
import app.btgpsdeck.core.ParkPolicy
import app.btgpsdeck.core.SignalState
import app.btgpsdeck.deck.link.Bridge
import app.btgpsdeck.deck.link.PhoneChoice
import app.btgpsdeck.deck.link.PositionSource
import app.btgpsdeck.deck.location.MockGpsSink
import app.btgpsdeck.deck.music.RadioRemote
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val NOTIFICATION_ID = 1
private const val CHANNEL_ID = "bridge"

/** Longer than any drive. The service releases its wake lock itself; this is for the day when that has a bug. */
private const val WAKE_LOCK_LIMIT_MS = 12 * 60 * 60 * 1000L

/** The deck shows the countdown at once. The sound waits, as the power also drops for a moment when the engine starts. */
private const val PARK_ALERT_AFTER_MS = 5000L

/** A tablet on battery with its screen off is not guiding anybody. */
private const val SCREEN_OFF_LIMIT_MS = 30_000L

/** Nor is one that has lost its phone for so long. The map keeps the screen on by itself, so the screen says nothing. */
private const val NO_PHONE_LIMIT_MS = 5 * 60_000L

/** Faster than a GPS thinks that a parked car is. */
private const val MOVING_MPS = 2f

/** The phone usually answers within a few seconds. */
private const val RESTART_GRACE_MS = 15_000L

/** The bridge does not go on for a radio that does not answer. */
private const val RADIO_PAUSES_WITHIN_MS = 5000L

/** Keeps the bridge running while the map is in front, and ends it when the drive is over. */
class DeckLinkService : Service() {
    private val scope = MainScope()
    private val heat = HeatPolicy()
    private val events = Events()
    private lateinit var wakeLock: PowerManager.WakeLock
    private lateinit var foregroundNotification: Notification
    private lateinit var sink: MockGpsSink
    private lateinit var alerts: Alerts
    private lateinit var mapButtons: MapButtonsWindow

    private var source: PositionSource? = null
    private var bridge: Bridge? = null
    private var bridgeJob: Job? = null
    private var park = ParkPolicy()
    private var parkJob: Job? = null
    private var idleJob: Job? = null

    /** What [idleJob] waits for. Null: nothing, the tablet is in use. */
    private var idleLimitMs: Long? = null
    private var lastStartId = 0
    private var plugged = false
    private var screenOn = true

    /** Without this, a loss would show only with the next position. Android calls it on a thread of its own. */
    private val onMockLocationChoice = AppOpsManager.OnOpChangedListener { _, _ ->
        scope.launch { bridge?.onSink(sink.open()) }
    }

    override fun onCreate() {
        super.onCreate()
        log("service starts")
        val power = getSystemService(PowerManager::class.java)
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "btgpsdeck:bridge")
        wakeLock.setReferenceCounted(false)
        foregroundNotification = buildForegroundNotification()
        sink = MockGpsSink(getSystemService(LocationManager::class.java))
        screenOn = power.isInteractive
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        plugged = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        alerts = Alerts(this)
        mapButtons = MapButtonsWindow(this, scope)
        scope.launch { deckVisible.collect { arrangeMapButtons() } }
        registerReceiver(events, events.filter)
        getSystemService(AppOpsManager::class.java)
            .startWatchingMode(AppOpsManager.OPSTR_MOCK_LOCATION, packageName, onMockLocationChoice)
    }

    /** Runs whenever the deck comes to the screen, and without an intent when the system restarts a killed service. */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (!becomeForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        val wanted = findSource(this)
        if (wanted == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!wakeLock.isHeld) wakeLock.acquire(WAKE_LOCK_LIMIT_MS)
        // This start may have come just before the end, which has then said that the bridge is gone: see [end].
        if (parkJob == null) alerts.onParkingCancelled()
        if (intent == null) {
            log("restarted by the system")
            alerts.onRestart()
            scope.launch {
                delay(RESTART_GRACE_MS)
                alerts.onRestartOver(mutableState.value)
            }
            // The power may have gone while nobody was watching. Without this, a parked car would never count down.
            park.onPower(true, SystemClock.elapsedRealtime())
        }
        if (intent?.action == ACTION_KEEP_ON) keepOn()
        val mockLocation = sink.open()
        if (wanted.id != source?.id) {
            if (intent != null) alerts.onNewPhone()
            startBridge(wanted)
        }
        bridge?.let {
            it.onSink(mockLocation)
            it.onBluetooth(!wanted.needsBluetooth || isBluetoothOn())
            mutableState.value = it.state.value
        }
        checkDriveEnd()
        return START_STICKY
    }

    override fun onDestroy() {
        log("service ends")
        unregisterReceiver(events)
        getSystemService(AppOpsManager::class.java).stopWatchingMode(onMockLocationChoice)
        mapButtons.show(false)
        scope.cancel()
        alerts.close()
        sink.close()
        if (wakeLock.isHeld) wakeLock.release()
        mutableState.value = DeckState()
        mutableTablet.value = TabletState()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        arrangeMapButtons()
    }

    private fun startBridge(wanted: PositionSource) {
        bridgeJob?.cancel()
        source = wanted
        val bridge = Bridge(wanted.name, wanted.transport, sink, SystemClock::elapsedRealtimeNanos, ::log)
        this.bridge = bridge
        bridgeJob = scope.launch {
            launch {
                bridge.state.collect {
                    val signalChanged = it.signal != mutableState.value.signal
                    mutableState.value = it
                    alerts.onBridge(it)
                    if (signalChanged) checkDriveEnd()
                }
            }
            bridge.run()
        }
    }

    private fun isBluetoothOn() = getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true

    private fun keepOn() {
        if (parkJob != null) log("the driver goes on without power")
        park.onCancel()
    }

    /** Never on an upright screen: the deck is for landscape, and there they cover what others show at the bottom. */
    private fun arrangeMapButtons() = mapButtons.show(
        bridge != null && screenOn && !deckVisible.value &&
            resources.configuration.orientation != Configuration.ORIENTATION_PORTRAIT,
    )

    /** Looks at power and screen again. Everything that keeps running on a parked car's battery ends in here. */
    private fun checkDriveEnd() {
        park.onPower(plugged, SystemClock.elapsedRealtime())
        val counting = park.remainingMs(SystemClock.elapsedRealtime()) != null
        if (!counting) stopCountdown() else if (parkJob == null) parkJob = scope.launch { countDown() }

        val limitMs = when {
            plugged || counting -> null
            !screenOn -> SCREEN_OFF_LIMIT_MS
            mutableState.value.signal == SignalState.NO_LINK -> NO_PHONE_LIMIT_MS
            else -> null
        }
        if (limitMs != idleLimitMs) {
            idleJob?.cancel()
            idleLimitMs = limitMs
            idleJob = limitMs?.let { scope.launch { endAfter(it) } }
        }
        mutableTablet.value = mutableTablet.value.copy(plugged = plugged)
        arrangeMapButtons()
    }

    private suspend fun endAfter(limitMs: Long) {
        delay(limitMs)
        idleLimitMs = null
        alerts.onParked(moved = false)
        end(if (screenOn) "no power and no phone" else "no power and the screen is off")
    }

    private suspend fun countDown() {
        log("no power: counting down")
        var alerted = false
        var moved = false // At any time since the power went. The car may stand at a red light when the time is up.
        while (true) {
            val leftMs = park.remainingMs(SystemClock.elapsedRealtime()) ?: return
            if (leftMs == 0L) break
            if ((mutableState.value.lastFix?.speedMps ?: 0f) >= MOVING_MPS) moved = true
            if (!alerted && leftMs <= ParkPolicy.COUNTDOWN_MS - PARK_ALERT_AFTER_MS) {
                alerted = true
                alerts.onParking(leftMs)
            }
            mutableTablet.value = mutableTablet.value.copy(parkSeconds = ((leftMs + 999) / 1000).toInt())
            delay((leftMs - 1) % 1000 + 1) // Until the number of whole seconds changes.
        }
        parkJob = null
        mutableTablet.value = mutableTablet.value.copy(parkSeconds = null)
        alerts.onParked(moved)
        // If a start is waiting, this service goes on. The driver then uses it on battery, on purpose.
        park = ParkPolicy()
        end("parked: no power")
    }

    private fun stopCountdown() {
        if (parkJob == null) return
        parkJob?.cancel()
        parkJob = null
        alerts.onParkingCancelled()
        mutableTablet.value = mutableTablet.value.copy(parkSeconds = null)
    }

    private suspend fun end(reason: String) {
        log("the drive is over: $reason")
        val startId = lastStartId
        withTimeoutOrNull(RADIO_PAUSES_WITHIN_MS) { RadioRemote(this@DeckLinkService).pauseForGood() }
        // Not if the deck was opened meanwhile: onStartCommand has then run again, or is about to.
        stopSelfResult(startId)
    }

    private fun onTemperature(tenths: Int) {
        val hot = heat.onTemperature(tenths)
        val old = mutableTablet.value
        if (hot != old.hot) {
            log(if (hot) "battery is hot" else "battery has cooled down")
            alerts.onHeat(hot)
        }
        val oldDegrees = old.temperatureTenths?.let { Math.floorDiv(it, 10) }
        val newDegrees = Math.floorDiv(tenths, 10)
        if (hot != old.hot || oldDegrees != newDegrees) {
            mutableTablet.value = old.copy(temperatureTenths = tenths, hot = hot)
        }
    }

    private inner class Events : BroadcastReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(LocationManager.MODE_CHANGED_ACTION)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }

        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> plugged = true
                Intent.ACTION_POWER_DISCONNECTED -> plugged = false
                Intent.ACTION_SCREEN_ON -> screenOn = true
                Intent.ACTION_SCREEN_OFF -> screenOn = false
                Intent.ACTION_BATTERY_CHANGED -> {
                    val unknown = Int.MIN_VALUE
                    val tenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, unknown)
                    if (tenths != unknown) onTemperature(tenths)
                    // It comes again and again, so a missed notice about the power does not last.
                    val source = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, unknown)
                    if (source == unknown || (source != 0) == plugged) return
                    plugged = source != 0
                }
                LocationManager.MODE_CHANGED_ACTION -> {
                    bridge?.onSink(sink.open())
                    return
                }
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

    private fun becomeForeground(): Boolean = try {
        startForeground(NOTIFICATION_ID, foregroundNotification, FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        true
    } catch (e: SecurityException) {
        log("foreground service refused: $e")
        false
    } catch (e: IllegalStateException) { // ForegroundServiceStartNotAllowedException is one.
        log("foreground service refused: $e")
        false
    }

    private fun buildForegroundNotification(): Notification {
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

        private val mutableTablet = MutableStateFlow(TabletState())
        val tablet: StateFlow<TabletState> = mutableTablet.asStateFlow()

        /** Whether the deck itself can be seen. The buttons over the map are for all the other time. */
        internal val deckVisible = MutableStateFlow(false)

        private const val ACTION_KEEP_ON = "app.btgpsdeck.deck.KEEP_ON"

        /** The chosen phone. The debug build's replay puts a recorded drive here. */
        internal var findSource: (Context) -> PositionSource? = { PhoneChoice(it).load() }

        /** Call it while the app is on screen. Starting it again is fine and also notices a newly chosen phone. */
        fun start(context: Context) = startWith(context, Intent(context, DeckLinkService::class.java))

        /** Ends the parking countdown. If the bridge has ended in the meantime, this starts it again. */
        fun keepOn(context: Context) = startWith(context, keepOnIntent(context))

        private fun startWith(context: Context, intent: Intent) {
            try {
                context.startForegroundService(intent)
            } catch (e: IllegalStateException) { // ForegroundServiceStartNotAllowedException is one.
                context.log("start refused: $e")
            }
        }

        internal fun keepOnIntent(context: Context) =
            Intent(context, DeckLinkService::class.java).setAction(ACTION_KEEP_ON)
    }
}
