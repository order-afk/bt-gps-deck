package app.btgpsdeck.deck.setup

import android.app.AppOpsManager
import android.app.Application
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import app.btgpsdeck.deck.DeckLinkService
import app.btgpsdeck.deck.SetupItem
import app.btgpsdeck.deck.SetupItem.BATTERY_EXEMPTION
import app.btgpsdeck.deck.SetupItem.BLUETOOTH
import app.btgpsdeck.deck.SetupItem.LOCATION
import app.btgpsdeck.deck.SetupItem.MOCK_LOCATION_APP
import app.btgpsdeck.deck.SetupItem.ORGANIC_MAPS
import app.btgpsdeck.deck.SetupItem.PHONE_CHOSEN
import app.btgpsdeck.deck.SetupItem.TURKISH_VOICE
import app.btgpsdeck.deck.link.PhoneChoice
import app.btgpsdeck.deck.link.PositionSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class SetupChecksTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val realSource = DeckLinkService.findSource
    private val adapter = app.getSystemService(BluetoothManager::class.java).adapter

    /** The voice is checked elsewhere, because the speech engine takes its time to answer. */
    private val readable = SetupItem.entries.toSet() - TURKISH_VOICE

    @Before
    fun setUp() {
        shadowOf(adapter).setEnabled(false)
        shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(false)
        mockLocation(AppOpsManager.MODE_ERRORED)
    }

    @After
    fun tearDown() {
        DeckLinkService.findSource = realSource
    }

    private fun mockLocation(mode: Int) = shadowOf(app.getSystemService(AppOpsManager::class.java))
        .setMode(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), app.packageName, mode)

    private fun installOrganicMaps() {
        val main = ComponentName("app.organicmaps.web", "Main")
        val launcher = IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        shadowOf(app.packageManager).addActivityIfNotPresent(main)
        shadowOf(app.packageManager).addIntentFilterForActivity(main, launcher)
    }

    @Test
    fun `each setting goes off the list on its own`() {
        assertEquals(readable, missingSettings(app))
        val steps = listOf<Pair<SetupItem, () -> Unit>>(
            BLUETOOTH to { shadowOf(adapter).setEnabled(true) },
            PHONE_CHOSEN to { PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco") },
            LOCATION to { shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(true) },
            MOCK_LOCATION_APP to { mockLocation(AppOpsManager.MODE_ALLOWED) },
            ORGANIC_MAPS to ::installOrganicMaps,
            BATTERY_EXEMPTION to {
                shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
            },
        )
        var expected = readable
        for ((item, fix) in steps) {
            fix()
            expected = expected - item
            assertEquals(expected, missingSettings(app))
        }
    }

    @Test
    fun `replay does not ask for Bluetooth`() {
        DeckLinkService.findSource = {
            PositionSource("replay", "Drive", { throw IOException() }, needsBluetooth = false)
        }
        assertEquals(readable - BLUETOOTH - PHONE_CHOSEN, missingSettings(app))
    }

    @Test
    fun `each setting has its own page, and the phone is chosen in the app`() {
        fun action(item: SetupItem) = settingsPage(item, app)?.action
        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, action(BLUETOOTH))
        assertNull(action(PHONE_CHOSEN))
        assertEquals(Settings.ACTION_LOCATION_SOURCE_SETTINGS, action(LOCATION))
        assertEquals("https://organicmaps.app/", settingsPage(ORGANIC_MAPS, app)?.dataString)
        assertEquals("com.android.settings.TTS_SETTINGS", action(TURKISH_VOICE))
        assertEquals("package:${app.packageName}", settingsPage(BATTERY_EXEMPTION, app)?.dataString)
    }

    @Test
    fun `hidden developer options lead to the build number first`() {
        val developer = Settings.Global.DEVELOPMENT_SETTINGS_ENABLED
        Settings.Global.putInt(app.contentResolver, developer, 0)
        assertEquals(Settings.ACTION_DEVICE_INFO_SETTINGS, settingsPage(MOCK_LOCATION_APP, app)?.action)
        Settings.Global.putInt(app.contentResolver, developer, 1)
        assertEquals(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, settingsPage(MOCK_LOCATION_APP, app)?.action)
    }
}
