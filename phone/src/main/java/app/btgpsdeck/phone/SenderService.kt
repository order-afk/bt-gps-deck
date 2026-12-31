package app.btgpsdeck.phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val NOTIFICATION_ID = 1
private const val CHANNEL_ID = "sender"

/** Longer than any drive. The service releases its wake lock itself; this is for the day when that has a bug. */
private const val WAKE_LOCK_LIMIT_MS = 12 * 60 * 60 * 1000L

/** Exists only while the tablet is connected or about to call. [Sender] decides when that is over. */
class SenderService : Service() {
    private val scope = MainScope()
    private var sender: Sender? = null
    private var wakeAgain = false
    private var lastStartId = 0
    private var foregroundTypes = 0
    private lateinit var wakeLock: PowerManager.WakeLock
    private lateinit var foregroundNotification: Notification

    override fun onCreate() {
        super.onCreate()
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "btgpsdeck:sender")
        wakeLock.setReferenceCounted(false)
        foregroundNotification = buildForegroundNotification()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (intent == null) log("restarted by the system")
        // Without the location type the tablet still hears what is wrong.
        if (!becomeLocationService(force = true) && !becomeForeground(FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)) {
            stopSelf()
            return START_NOT_STICKY
        }
        val running = sender
        if (running == null) startSender() else if (!running.keepListening()) wakeAgain = true
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        if (wakeLock.isHeld) wakeLock.release()
        mutableConnected.value = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startSender() {
        wakeLock.acquire(WAKE_LOCK_LIMIT_MS)
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null) {
            stopSelf()
            return
        }
        val sender = Sender(
            listenerOf(adapter, Tablets(this)::isChosen),
            AndroidGps(this, prepare = { becomeLocationService(force = false) }),
            SystemClock::elapsedRealtime,
            ::log,
        )
        this.sender = sender
        scope.launch {
            val watching = launch { sender.connected.collect { mutableConnected.value = it } }
            sender.run()
            watching.cancel()
            this@SenderService.sender = null
            if (wakeAgain) {
                wakeAgain = false
                startSender()
            } else {
                if (wakeLock.isHeld) wakeLock.release()
                // Not if the tablet gave a new sign in the meantime: onStartCommand is then about to run again.
                stopSelfResult(lastStartId)
            }
        }
    }

    /**
     * Android refuses the location type without the permission, and gives no positions without the type. It is tried again
     * while the service runs, so allowing the position later is enough.
     */
    private fun becomeLocationService(force: Boolean): Boolean {
        if (!mayUseLocation()) return false
        val types = FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or FOREGROUND_SERVICE_TYPE_LOCATION
        if (!force && foregroundTypes == types) return true
        return becomeForeground(types)
    }

    private fun becomeForeground(types: Int): Boolean = try {
        startForeground(NOTIFICATION_ID, foregroundNotification, types)
        foregroundTypes = types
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
            CHANNEL_ID, getString(R.string.channel_sender), NotificationManager.IMPORTANCE_LOW,
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(getString(R.string.notification_sender))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        private val mutableConnected = MutableStateFlow(false)

        /** A tablet is connected and gets positions. */
        val connected: StateFlow<Boolean> = mutableConnected.asStateFlow()

        /** Tests put a listener of their own here. */
        internal var listenerOf: (BluetoothAdapter, (String) -> Boolean) -> TabletListener = ::RfcommListener

        /** [reason] goes into the log, to find out what wakes the phone and what does not. */
        fun start(context: Context, reason: String) {
            context.log("woken by: $reason")
            if (!context.mayUseBluetooth()) {
                context.log("no Bluetooth permission")
                return
            }
            try {
                context.startForegroundService(Intent(context, SenderService::class.java))
            } catch (e: IllegalStateException) { // ForegroundServiceStartNotAllowedException is one.
                context.log("start refused: $e")
            }
        }
    }
}
