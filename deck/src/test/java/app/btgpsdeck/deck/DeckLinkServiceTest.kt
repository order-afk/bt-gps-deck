package app.btgpsdeck.deck

import android.app.AppOpsManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.Signature
import android.location.LocationManager
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Looper
import android.os.Process
import app.btgpsdeck.core.OwnRadio
import app.btgpsdeck.core.SignalState
import app.btgpsdeck.deck.link.FakePhone
import app.btgpsdeck.deck.link.PhoneTransport
import app.btgpsdeck.deck.link.PositionSource
import app.btgpsdeck.deck.link.SendingPhone
import app.btgpsdeck.deck.location.TestProviders
import app.btgpsdeck.deck.music.MusicAccess
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager
import org.robolectric.util.ReflectionHelpers
import java.io.IOException
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [TestProviders::class])
class DeckLinkServiceTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val realSource = DeckLinkService.findSource
    private val adapter = app.getSystemService(BluetoothManager::class.java).adapter
    private val outOfReach = PhoneTransport { throw IOException("out of reach") }
    private lateinit var service: ServiceController<DeckLinkService>
    private var destroyed = true

    private val stopped get() = shadowOf(service.get()).isStoppedBySelf
    private val wakeLockHeld get() = ShadowPowerManager.getLatestWakeLock().isHeld

    @Before
    fun setUp() {
        TestProviders.reset()
        shadowOf(adapter).setEnabled(true)
        DeckLinkService.findSource = { PositionSource("AA", "Poco", outOfReach) }
    }

    @After
    fun tearDown() {
        if (!destroyed) destroy()
        DeckLinkService.findSource = realSource
    }

    /** Its state is static, so a service that is left running would show up in other tests. */
    private fun destroy() {
        service.destroy()
        destroyed = true
    }

    private fun start(plugged: Boolean, intent: Intent? = Intent()) {
        app.sendStickyBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED)
                .putExtra(BatteryManager.EXTRA_PLUGGED, if (plugged) BatteryManager.BATTERY_PLUGGED_AC else 0),
        )
        service = Robolectric.buildService(DeckLinkService::class.java, intent).create()
        destroyed = false
        service.get().onStartCommand(intent, 0, 1)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun event(action: String) {
        app.sendBroadcast(Intent(action))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun bluetooth(state: Int) {
        app.sendBroadcast(Intent(BluetoothAdapter.ACTION_STATE_CHANGED).putExtra(BluetoothAdapter.EXTRA_STATE, state))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun pass(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))

    @Test
    fun `without a chosen phone it ends at once and leaves nothing behind`() {
        DeckLinkService.findSource = { null }
        start(plugged = true)
        assertTrue(stopped)
        destroy()
        assertFalse(wakeLockHeld)
        assertNull(TestProviders.enabled)
    }

    @Test
    fun `in the car it keeps going, and the provider exists before the first position`() {
        start(plugged = true)
        pass(3600)
        event(Intent.ACTION_SCREEN_OFF)
        pass(3600)
        assertFalse(stopped)
        assertTrue(wakeLockHeld)
        assertEquals(true, TestProviders.enabled)
        assertEquals(
            DeckState(SignalState.NO_LINK, phoneName = "Poco", sink = SinkResult.OK),
            DeckLinkService.state.value,
        )
    }

    @Test
    fun `power gone for 30 seconds ends it and leaves nothing behind`() {
        start(plugged = true)
        event(Intent.ACTION_POWER_DISCONNECTED)
        pass(29)
        assertFalse(stopped)
        pass(1)
        assertTrue(stopped)
        destroy()
        assertFalse(wakeLockHeld)
        assertNull(TestProviders.enabled)
        assertEquals(DeckState(), DeckLinkService.state.value)
    }

    @Test
    fun `power that comes back in time, as when the engine starts, keeps it going`() {
        start(plugged = true)
        event(Intent.ACTION_POWER_DISCONNECTED)
        pass(5)
        event(Intent.ACTION_POWER_CONNECTED)
        pass(60)
        assertFalse(stopped)
    }

    private fun alert(title: Int) =
        shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
            .singleOrNull { shadowOf(it).contentTitle == app.getString(title) }

    private val parkSeconds get() = DeckLinkService.tablet.value.parkSeconds

    @Test
    fun `countdown shows every second, and the map hears about it after five`() {
        start(plugged = true)
        assertNull(parkSeconds)
        event(Intent.ACTION_POWER_DISCONNECTED)
        assertEquals(30, parkSeconds)
        pass(4)
        assertEquals(26, parkSeconds)
        assertNull("an engine start is no news", alert(R.string.alert_parking))
        pass(1)
        assertNotNull(alert(R.string.alert_parking))
        pass(24)
        assertEquals(1, parkSeconds)
        pass(1)
        assertNull(parkSeconds)
        assertTrue(stopped)
        destroy()
        assertNull(alert(R.string.alert_parking))
        assertNotNull("the map may still be in front", alert(R.string.alert_parked))
    }

    @Test
    fun `driver who goes on without power is not asked again, until the screen goes off`() {
        startWithPhone(plugged = true)
        event(Intent.ACTION_POWER_DISCONNECTED)
        pass(10)
        val button = alert(R.string.alert_parking)!!.actions.single()
        service.get().onStartCommand(shadowOf(button.actionIntent).savedIntent, 0, 2)
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(parkSeconds)
        assertNull(alert(R.string.alert_parking))
        event(Intent.ACTION_SCREEN_ON)
        sendUntilLive()
        drive(3600)
        assertFalse(stopped)

        event(Intent.ACTION_SCREEN_OFF)
        pass(29)
        assertFalse(stopped)
        pass(1)
        assertTrue(stopped)
    }

    @Test
    fun `opening the deck during the countdown does not cancel it`() {
        start(plugged = true)
        event(Intent.ACTION_POWER_DISCONNECTED)
        pass(10)
        service.get().onStartCommand(Intent(), 0, 2)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(20, parkSeconds)
        assertNotNull(alert(R.string.alert_parking))
    }

    @Test
    fun `on battery from the start it runs as long as the screen is on`() {
        startWithPhone(plugged = false)
        drive(3600)
        assertFalse(stopped)
        event(Intent.ACTION_SCREEN_OFF)
        drive(30)
        assertTrue(stopped)
    }

    @Test
    fun `restarted by the system without power it counts down, as the car may be parked`() {
        start(plugged = false, intent = null)
        assertEquals(30, parkSeconds)
        pass(30)
        assertTrue(stopped)
    }

    private val phone = SendingPhone()

    private fun startWithPhone(plugged: Boolean, intent: Intent? = Intent()) {
        DeckLinkService.findSource = { PositionSource("AA", "Poco", phone) }
        start(plugged, intent)
    }

    private fun drive(seconds: Int, speedMps: Float = 13.9f) = repeat(seconds) {
        phone.sendPosition(speedMps)
        pass(1)
    }

    /** While it hears nothing, the bridge hangs up and calls again, so the first position may go nowhere. */
    private fun sendUntilLive() = repeat(30) {
        if (DeckLinkService.state.value.signal == SignalState.LIVE) return@repeat
        pass(1)
        phone.sendPosition()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun makesSound(alert: Notification) = alert.groupAlertBehavior != Notification.GROUP_ALERT_SUMMARY &&
        alert.flags and Notification.FLAG_ONLY_ALERT_ONCE == 0

    @Test
    fun `end of the bridge is heard when the car still moves, and silent when it stands`() {
        startWithPhone(plugged = true)
        event(Intent.ACTION_POWER_DISCONNECTED)
        drive(25)
        drive(5, speedMps = 0f) // A red light is not the end of the drive.
        assertTrue(makesSound(alert(R.string.alert_parked)!!))

        event(Intent.ACTION_POWER_CONNECTED)
        event(Intent.ACTION_POWER_DISCONNECTED)
        drive(30, speedMps = 0f)
        assertFalse(makesSound(alert(R.string.alert_parked)!!))
    }

    @Test
    fun `end because of a dark screen leaves a silent message, as the map may still be in front`() {
        start(plugged = false)
        event(Intent.ACTION_SCREEN_OFF)
        pass(30)
        destroy()
        assertFalse(makesSound(alert(R.string.alert_parked)!!))
    }

    @Test
    fun `on battery it ends five minutes after the phone is gone, even if the map keeps the screen on`() {
        startWithPhone(plugged = false)
        drive(600)
        assertFalse(stopped)
        DeckLinkService.findSource = { PositionSource("BB", "Gone", outOfReach) }
        service.get().onStartCommand(Intent(), 0, 2)
        pass(299)
        assertFalse(stopped)
        pass(1)
        assertTrue(stopped)
    }

    @Test
    fun `power that went without a notice is found with the next battery reading`() {
        start(plugged = true)
        app.sendBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_PLUGGED, 0))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(30, parkSeconds)
    }

    private fun live() = DeckState(SignalState.LIVE, lastFix = FakePhone.FIX, phoneName = "Poco", sink = SinkResult.OK)

    @Test
    fun `restarted by the system during a drive, it says so when the phone stays away`() {
        Alerts(app).onBridge(live()) // The process that was killed.
        start(plugged = true, intent = null)
        pass(14)
        assertNull("the phone usually answers in a few seconds", alert(R.string.alert_signal_lost))
        pass(1)
        assertNotNull(alert(R.string.alert_signal_lost))
    }

    @Test
    fun `restart in which the phone answers, or that had nothing to lose, makes no sound`() {
        Alerts(app).onBridge(live())
        startWithPhone(plugged = true, intent = null)
        drive(20)
        assertNull(alert(R.string.alert_signal_lost))
        destroy()

        DeckLinkService.findSource = { PositionSource("AA", "Poco", outOfReach) }
        start(plugged = true, intent = null)
        pass(60)
        assertNull(alert(R.string.alert_signal_lost))
    }

    @Test
    fun `warning about heat from a killed process does not stay for ever`() {
        Alerts(app).onHeat(true)
        start(plugged = true, intent = null)
        assertNull(alert(R.string.alert_heat))
    }

    @Test
    fun `tablet's own location switched off is not live, and is heard over the map`() {
        startWithPhone(plugged = true)
        drive(2)
        TestProviders.locationOn = false
        event(LocationManager.MODE_CHANGED_ACTION)
        drive(1)
        assertEquals(SignalState.WAITING, DeckLinkService.state.value.signal)
        assertEquals(1, alerts.size)
        TestProviders.locationOn = true
        event(LocationManager.MODE_CHANGED_ACTION)
        drive(1)
        assertEquals(SignalState.LIVE, DeckLinkService.state.value.signal)
        assertEquals(0, alerts.size)
    }

    @Test
    fun `lost signal is announced once per loss, however often the phone answers in between`() {
        startWithPhone(plugged = true)
        pass(60)
        assertNull("nothing to lose yet", alert(R.string.alert_signal_lost))

        sendUntilLive()
        pass(8)
        assertNull(alert(R.string.alert_signal_lost))
        pass(1)
        assertNotNull(alert(R.string.alert_signal_lost))

        // The driver has read it. The bridge connects again and again meanwhile.
        app.getSystemService(NotificationManager::class.java).cancelAll()
        pass(120)
        assertNull(alert(R.string.alert_signal_lost))

        sendUntilLive()
        pass(9)
        assertNotNull("a second loss counts too", alert(R.string.alert_signal_lost))
        sendUntilLive()
        assertNull(alert(R.string.alert_signal_lost))
    }

    private fun temperature(tenths: Int) {
        app.sendBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_TEMPERATURE, tenths))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `hot battery is announced once, and the bridge goes on`() {
        start(plugged = true)
        temperature(449)
        assertNull(alert(R.string.alert_heat))
        temperature(450)
        assertNotNull(alert(R.string.alert_heat))
        app.getSystemService(NotificationManager::class.java).cancelAll()
        temperature(470)
        assertNull(alert(R.string.alert_heat))
        assertEquals(TabletState(plugged = true, temperatureTenths = 470, hot = true), DeckLinkService.tablet.value)
        assertFalse(stopped)
        temperature(429)
        assertFalse(DeckLinkService.tablet.value.hot)
        temperature(451)
        assertNotNull(alert(R.string.alert_heat))
        destroy()
        assertNull(alert(R.string.alert_heat))
        assertEquals(TabletState(), DeckLinkService.tablet.value)
    }

    @Test
    fun `sub-degree temperature jitter does not spam TabletState while preserving 45 C and 43 C hysteresis`() {
        start(plugged = true)
        val emitted = mutableListOf<TabletState>()
        val job = kotlinx.coroutines.MainScope().launch {
            DeckLinkService.tablet.collect { emitted += it }
        }
        try {
            shadowOf(Looper.getMainLooper()).idle()
            emitted.clear()

            temperature(441)
            temperature(445)
            temperature(449)
            assertEquals("same whole degree 44 C emits once", 1, emitted.size)
            assertFalse(emitted.last().hot)

            temperature(450)
            temperature(453)
            temperature(459)
            assertEquals("crossing 45.0 C emits once, sub-degree 45.x skipped", 2, emitted.size)
            assertTrue(emitted.last().hot)

            temperature(430)
            temperature(434)
            temperature(439)
            assertEquals("43.0 C stays hot (hysteresis), sub-degree 43.x skipped", 3, emitted.size)
            assertTrue(emitted.last().hot)

            temperature(429)
            assertEquals("42.9 C clears hot immediately", 4, emitted.size)
            assertFalse(emitted.last().hot)
        } finally {
            job.cancel()
        }
    }

    @Test
    fun `Alerts skips redundant cancel IPCs during steady LIVE and OK fixes and cancels once on recovery`() {
        val cancelled = mutableListOf<Int>()
        val alerts = Alerts(app) { nm, id ->
            cancelled += id
            nm.cancel(id)
        }
        // First healthy state clears conservative initial flags once.
        alerts.onBridge(live())
        cancelled.clear()

        // Steady-state LIVE + OK fixes must invoke cancel zero times.
        repeat(10) { alerts.onBridge(live()) }
        assertEquals(emptyList<Int>(), cancelled)

        // Signal loss -> recovery invokes cancel exactly once.
        alerts.onBridge(DeckState(SignalState.LOST, phoneName = "Poco", sink = SinkResult.OK))
        assertNotNull(alert(R.string.alert_signal_lost))
        repeat(5) { alerts.onBridge(live()) }
        assertNull(alert(R.string.alert_signal_lost))
        assertEquals(1, cancelled.size)

        // Mock location loss -> recovery invokes cancel exactly once.
        cancelled.clear()
        alerts.onBridge(DeckState(SignalState.WAITING, phoneName = "Poco", sink = SinkResult.NOT_ALLOWED))
        assertEquals(1, this.alerts.size)
        repeat(5) { alerts.onBridge(live()) }
        assertEquals(0, this.alerts.size)
        assertEquals(1, cancelled.size)
    }

    @Test
    fun `restarted by the system in a parked car with the screen off, it ends too`() {
        shadowOf(app.getSystemService(android.os.PowerManager::class.java)).turnScreenOn(false)
        start(plugged = false, intent = null)
        pass(30)
        assertTrue(stopped)
    }

    @Test
    fun `start that comes just before the end is not lost`() {
        start(plugged = true)
        event(Intent.ACTION_POWER_DISCONNECTED)
        service.get().onStartCommand(Intent(), 0, 2)
        event(Intent.ACTION_SCREEN_OFF)
        pass(30)
        // With the newest id, Android refuses to stop the service when yet another start is waiting.
        assertEquals(2, shadowOf(service.get()).stopSelfResultId)
    }

    @Test
    fun `own radio is asked to pause before the bridge ends, and cannot hold it up`() {
        for (name in listOf(app.packageName, OwnRadio.PACKAGE)) {
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(name, "Main"))
            @Suppress("DEPRECATION")
            shadowOf(app.packageManager).getInternalMutablePackageInfo(name).signatures = arrayOf(Signature("aa"))
        }
        val component = MusicAccess.component(app)
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationListenerAccessGranted(component, true)
        val controller = MediaController(app, MediaSession(app, "radio").sessionToken)
        ReflectionHelpers.setField(controller, "mPackageName", OwnRadio.PACKAGE)
        val playing = PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f).build()
        shadowOf(controller).setPlaybackState(playing)
        shadowOf(app.getSystemService(MediaSessionManager::class.java)).addController(controller)

        start(plugged = true)
        event(Intent.ACTION_POWER_DISCONNECTED)
        pass(30)
        assertFalse("it waits for the radio, which does not answer here", stopped)
        pass(5)
        assertTrue("pause at the end of the drive to ${OwnRadio.PACKAGE} had no effect" in app.eventLog().read())
        assertTrue(stopped)
    }

    @Test
    fun `Bluetooth coming back is noticed at once`() {
        var calls = 0
        DeckLinkService.findSource = {
            val counting = PhoneTransport {
                calls++
                throw IOException("out of reach")
            }
            PositionSource("AA", "Poco", counting)
        }
        start(plugged = true)
        pass(60)
        bluetooth(BluetoothAdapter.STATE_OFF)
        val before = calls
        bluetooth(BluetoothAdapter.STATE_ON)
        assertEquals(before + 1, calls)
    }

    @Test
    fun `Bluetooth switched off while connected shows before the link is gone`() {
        startWithPhone(plugged = true)
        phone.sendPosition()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(SignalState.LIVE, DeckLinkService.state.value.signal)
        assertFalse(DeckLinkService.state.value.bluetoothOff)

        bluetooth(BluetoothAdapter.STATE_TURNING_OFF)
        assertTrue(DeckLinkService.state.value.bluetoothOff)
        bluetooth(BluetoothAdapter.STATE_OFF)
        pass(120)
        assertTrue(DeckLinkService.state.value.bluetoothOff)
        bluetooth(BluetoothAdapter.STATE_TURNING_ON)
        assertTrue(DeckLinkService.state.value.bluetoothOff)
        bluetooth(BluetoothAdapter.STATE_ON)
        assertFalse(DeckLinkService.state.value.bluetoothOff)
    }

    @Test
    fun `Bluetooth that is off from the start shows, except in a replay`() {
        shadowOf(adapter).setEnabled(false)
        start(plugged = true)
        assertTrue(DeckLinkService.state.value.bluetoothOff)

        DeckLinkService.findSource = { PositionSource("replay", "Drive", outOfReach, needsBluetooth = false) }
        service.get().onStartCommand(Intent(), 0, 2)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Drive", DeckLinkService.state.value.phoneName)
        assertFalse(DeckLinkService.state.value.bluetoothOff)
    }

    @Test
    fun `position is not live until the mock location app is chosen`() {
        val phone = SendingPhone()
        DeckLinkService.findSource = { PositionSource("AA", "Poco", phone) }
        TestProviders.allowed = false
        start(plugged = true)
        phone.sendPosition()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(SignalState.WAITING, DeckLinkService.state.value.signal)
        assertEquals(SinkResult.NOT_ALLOWED, DeckLinkService.state.value.sink)

        TestProviders.allowed = true
        phone.sendPosition()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(SignalState.LIVE, DeckLinkService.state.value.signal)
        assertEquals(SinkResult.OK, DeckLinkService.state.value.sink)
    }

    @Test
    fun `missing mock location choice shows before the phone is even there`() {
        TestProviders.allowed = false
        start(plugged = true)
        assertEquals(SinkResult.NOT_ALLOWED, DeckLinkService.state.value.sink)
        // The user picks the app in the settings and comes back to the deck.
        TestProviders.allowed = true
        service.get().onStartCommand(Intent(), 0, 2)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(SinkResult.OK, DeckLinkService.state.value.sink)
    }

    /** What the developer options do when the user picks another app, or this one again. */
    private fun chooseAsMockLocationApp(chosen: Boolean) {
        TestProviders.allowed = chosen
        shadowOf(app.getSystemService(AppOpsManager::class.java)).setMode(
            AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), app.packageName,
            if (chosen) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_ERRORED,
        )
        shadowOf(Looper.getMainLooper()).idle()
    }

    private val alerts
        get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
            .filter { shadowOf(it).contentTitle == app.getString(R.string.alert_mock_lost) }

    @Test
    fun `losing the mock location choice shows at once, over the map too, even while no position arrives`() {
        DeckLinkService.findSource = { PositionSource("AA", "Poco", SendingPhone()) }
        start(plugged = true)
        assertEquals(0, alerts.size)

        chooseAsMockLocationApp(false)
        assertEquals(SinkResult.NOT_ALLOWED, DeckLinkService.state.value.sink)
        assertEquals(1, alerts.size)
        assertEquals(MainActivity.ACTION_SETUP, shadowOf(alerts.single().contentIntent).savedIntent.action)

        chooseAsMockLocationApp(true)
        assertEquals(SinkResult.OK, DeckLinkService.state.value.sink)
        assertEquals(0, alerts.size)

        chooseAsMockLocationApp(false)
        assertEquals("a second loss counts too", 1, alerts.size)
        destroy()
        assertEquals(0, alerts.size)
    }

    @Test
    fun `mock location choice that was never made is for the setup, not an alert`() {
        TestProviders.allowed = false
        start(plugged = true)
        chooseAsMockLocationApp(false)
        assertEquals(SinkResult.NOT_ALLOWED, DeckLinkService.state.value.sink)
        assertEquals(0, alerts.size)
    }

    @Test
    fun `start that Android refuses is logged and does not crash`() {
        val refusing = object : android.content.ContextWrapper(app) {
            override fun startForegroundService(service: Intent): ComponentName? =
                throw IllegalStateException("not allowed")
        }
        DeckLinkService.start(refusing)
        assertTrue(app.eventLog().read(), "start refused" in app.eventLog().read())
    }
}

