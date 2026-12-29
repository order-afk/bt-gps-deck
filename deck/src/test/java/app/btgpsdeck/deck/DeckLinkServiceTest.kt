package app.btgpsdeck.deck

import android.app.AppOpsManager
import android.app.Application
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.os.BatteryManager
import android.os.Looper
import android.os.Process
import app.btgpsdeck.core.SignalState
import app.btgpsdeck.deck.link.PhoneTransport
import app.btgpsdeck.deck.link.PositionSource
import app.btgpsdeck.deck.link.SendingPhone
import app.btgpsdeck.deck.location.TestProviders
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
    private var destroyed = false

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
        start(plugged = true)
        event(Intent.ACTION_POWER_DISCONNECTED)
        pass(10)
        val button = alert(R.string.alert_parking)!!.actions.single()
        service.get().onStartCommand(shadowOf(button.actionIntent).savedIntent, 0, 2)
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(parkSeconds)
        assertNull(alert(R.string.alert_parking))
        event(Intent.ACTION_SCREEN_ON)
        pass(3600)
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
    }

    @Test
    fun `on battery from the start it runs as long as the screen is on`() {
        start(plugged = false)
        pass(3600)
        assertFalse(stopped)
        event(Intent.ACTION_SCREEN_OFF)
        pass(30)
        assertTrue(stopped)
    }

    @Test
    fun `restarted by the system without power it counts down, as the car may be parked`() {
        start(plugged = false, intent = null)
        assertEquals(30, parkSeconds)
        pass(30)
        assertTrue(stopped)
    }

    @Test
    fun `lost signal is announced once per loss, however often the phone answers in between`() {
        val phone = SendingPhone()
        DeckLinkService.findSource = { PositionSource("AA", "Poco", phone) }
        start(plugged = true)

        /** While it hears nothing, the bridge hangs up and calls again, so the first position may go nowhere. */
        fun sendUntilLive() = repeat(30) {
            if (DeckLinkService.state.value.signal == SignalState.LIVE) return@repeat
            pass(1)
            phone.sendPosition()
            shadowOf(Looper.getMainLooper()).idle()
        }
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
        val phone = SendingPhone()
        DeckLinkService.findSource = { PositionSource("AA", "Poco", phone) }
        start(plugged = true)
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
}
