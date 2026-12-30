package app.btgpsdeck.phone

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.BLUETOOTH_CONNECT
import android.app.Application
import android.app.ForegroundServiceStartNotAllowedException
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.companion.CompanionDeviceManager
import android.content.ComponentName

import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
import android.os.Looper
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
import org.robolectric.shadows.ShadowPowerManager
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class WakeUpTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val adapter = app.getSystemService(BluetoothManager::class.java).adapter
    private val tablet = adapter.getRemoteDevice("AA:BB:CC:DD:EE:01")
    private val headphones = adapter.getRemoteDevice("AA:BB:CC:DD:EE:02")

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(BLUETOOTH_CONNECT)
        shadowOf(app.getSystemService(CompanionDeviceManager::class.java)).addAssociation(tablet.address)
    }

    private fun connects(device: BluetoothDevice) {
        app.sendBroadcast(
            Intent(BluetoothDevice.ACTION_ACL_CONNECTED).setPackage(app.packageName)
                .putExtra(BluetoothDevice.EXTRA_DEVICE, device),
        )
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun startedService() = shadowOf(app).nextStartedService?.component?.className

    @Test
    fun `chosen tablet that connects starts the service, other devices do not`() {
        connects(headphones)
        assertNull(startedService())
        connects(tablet)
        assertEquals(SenderService::class.java.name, startedService())
    }

    @Test
    fun `companion device that appears starts the service`() {
        @Suppress("DEPRECATION")
        Robolectric.setupService(TabletPresenceService::class.java).onDeviceAppeared(tablet.address)
        assertEquals(SenderService::class.java.name, startedService())
    }

    @Test
    fun `start that Android refuses is logged and does not crash`() {
        val refusing = object : ContextWrapper(app) {
            override fun startForegroundService(service: Intent): ComponentName? =
                throw ForegroundServiceStartNotAllowedException("not allowed")
        }
        SenderService.start(refusing, "test")
        assertTrue(app.eventLog().read(), "start refused" in app.eventLog().read())
    }

    @Test
    fun `without the Bluetooth permission nothing is started`() {
        shadowOf(app).denyPermissions(BLUETOOTH_CONNECT)
        SenderService.start(app, "test")
        assertNull(startedService())
    }

    @Test
    fun `service that nobody calls ends within 30 seconds without a wake lock`() {
        val controller = Robolectric.buildService(SenderService::class.java, Intent()).create().startCommand(0, 1)
        val service = shadowOf(controller.get())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        assertFalse(service.isStoppedBySelf)
        assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10))
        assertTrue(service.isStoppedBySelf)
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
        controller.destroy()
    }

    @Test
    fun `location is part of the service type only when it is always allowed`() {
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION)
        val service = Robolectric.buildService(SenderService::class.java, Intent()).create().startCommand(0, 1).get()
        assertEquals(FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE, service.foregroundServiceType)

        shadowOf(app).grantPermissions(ACCESS_BACKGROUND_LOCATION)
        service.onStartCommand(Intent(), 0, 2)
        assertEquals(
            FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or FOREGROUND_SERVICE_TYPE_LOCATION,
            service.foregroundServiceType,
        )
    }

    @Test
    fun `wake-up while the previous run is shutting down starts a new one instead of stopping`() {
        val real = SenderService.listenerOf
        var created = 0
        lateinit var service: SenderService
        SenderService.listenerOf = { _, _ ->
            val number = ++created
            object : TabletListener {
                override suspend fun accept(): TabletConnection = kotlinx.coroutines.CompletableDeferred<TabletConnection>().await()
                override fun close() {
                    if (number == 1) service.onStartCommand(Intent(), 0, 2)
                }
            }
        }
        val controller = Robolectric.buildService(SenderService::class.java, Intent()).create()
        service = controller.get()
        try {
            service.onStartCommand(Intent(), 0, 1)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
            assertEquals("a fresh listener took over", 2, created)
            assertFalse(shadowOf(service).isStoppedBySelf)
            assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
            assertTrue(shadowOf(service).isStoppedBySelf)
            assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
        } finally {
            controller.destroy()
            SenderService.listenerOf = real
        }
    }
}

