package app.btgpsdeck.deck

import android.app.Application
import android.content.Intent
import android.os.BatteryManager
import android.os.Looper
import app.btgpsdeck.core.SignalState
import app.btgpsdeck.deck.link.PhoneTransport
import app.btgpsdeck.deck.link.PositionSource
import app.btgpsdeck.deck.location.TestProviders
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    private val outOfReach = PhoneTransport { throw IOException("out of reach") }
    private lateinit var service: ServiceController<DeckLinkService>

    private val stopped get() = shadowOf(service.get()).isStoppedBySelf
    private val wakeLockHeld get() = ShadowPowerManager.getLatestWakeLock().isHeld

    @Before
    fun setUp() {
        TestProviders.reset()
        DeckLinkService.findSource = { PositionSource("AA", "Poco", outOfReach) }
    }

    @After
    fun tearDown() {
        DeckLinkService.findSource = realSource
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

    private fun pass(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))

    @Test
    fun `without a chosen phone it ends at once and leaves nothing behind`() {
        DeckLinkService.findSource = { null }
        start(plugged = true)
        assertTrue(stopped)
        service.destroy()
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
        service.destroy()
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

    @Test
    fun `restarted by the system in a parked car with the screen off, it ends too`() {
        shadowOf(app.getSystemService(android.os.PowerManager::class.java)).turnScreenOn(false)
        start(plugged = false, intent = null)
        pass(30)
        assertTrue(stopped)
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
}
