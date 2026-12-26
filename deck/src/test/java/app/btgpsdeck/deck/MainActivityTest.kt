package app.btgpsdeck.deck

import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Intent
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import app.btgpsdeck.deck.link.PhoneChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val adapter: BluetoothAdapter = app.getSystemService(BluetoothManager::class.java).adapter

    @Before
    fun setUp() {
        shadowOf(adapter).setEnabled(true)
    }

    private fun pair(address: String, name: String): BluetoothDevice = adapter.getRemoteDevice(address).also {
        shadowOf(it).setName(name)
        shadowOf(it).setBondState(BluetoothDevice.BOND_BONDED)
    }

    @Test
    fun `phone is chosen once and the service starts`() {
        shadowOf(adapter).setBondedDevices(setOf(pair("AA:BB:CC:DD:EE:01", "Poco"), pair("AA:BB:CC:DD:EE:02", "Kulaklık")))
        ActivityScenario.launch(MainActivity::class.java).use {
            assertNull("nothing chosen yet", shadowOf(app).nextStartedService)
            compose.onNodeWithText("Poco").assertHeightIsAtLeast(56.dp).performClick()
            compose.onNodeWithText(app.getString(R.string.change_phone)).assertIsDisplayed()
        }
        assertEquals(DeckLinkService::class.java.name, shadowOf(app).nextStartedService.component?.className)

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText(app.getString(R.string.change_phone)).assertIsDisplayed()
        }
        assertEquals(DeckLinkService::class.java.name, shadowOf(app).nextStartedService.component?.className)
    }

    @Test
    fun `bridge that has ended does not claim to be searching, and one tap starts it again`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(app).clearStartedServices()
            compose.onNodeWithText(app.getString(R.string.signal_no_link)).assertDoesNotExist()
            compose.onNodeWithText(app.getString(R.string.connect)).assertHeightIsAtLeast(56.dp).performClick()
            compose.waitForIdle()
        }
        assertEquals(DeckLinkService::class.java.name, shadowOf(app).nextStartedService.component?.className)
    }

    @Test
    fun `tablet's own Bluetooth is named when it is off, not the phone`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        val service = Robolectric.buildService(DeckLinkService::class.java, Intent()).create().startCommand(0, 1)
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText(app.getString(R.string.signal_no_link)).assertIsDisplayed()
            app.sendBroadcast(
                Intent(BluetoothAdapter.ACTION_STATE_CHANGED)
                    .putExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.STATE_TURNING_OFF),
            )
            compose.waitForIdle()
            compose.onNodeWithText(app.getString(R.string.bluetooth_off)).assertIsDisplayed()
            compose.onNodeWithText(app.getString(R.string.signal_no_link)).assertDoesNotExist()
            compose.mainClock.advanceTimeBy(120_000)
            compose.onNodeWithText(app.getString(R.string.bluetooth_off)).assertIsDisplayed()
            compose.onNodeWithText(app.getString(R.string.phone_silent)).assertDoesNotExist()
        }
        service.destroy()
    }

    @Test
    fun `phone that does not answer for a minute gets a hint about what to do`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        val service = Robolectric.buildService(DeckLinkService::class.java, Intent()).create().startCommand(0, 1)
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText(app.getString(R.string.signal_no_link)).assertIsDisplayed()
            compose.mainClock.advanceTimeBy(58_000)
            compose.onNodeWithText(app.getString(R.string.phone_silent)).assertDoesNotExist()
            compose.mainClock.advanceTimeBy(3000)
            compose.onNodeWithText(app.getString(R.string.phone_silent)).assertIsDisplayed()
        }
        service.destroy()
    }

    @Test
    fun `without a paired phone it says what to do`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText(app.getString(R.string.no_paired_phone)).assertIsDisplayed()
        }
    }
}
