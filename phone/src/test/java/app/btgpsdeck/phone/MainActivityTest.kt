package app.btgpsdeck.phone

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.BLUETOOTH_CONNECT
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.companion.CompanionDeviceManager
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowBuild

@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val adapter = app.getSystemService(BluetoothManager::class.java).adapter
    private val companions = shadowOf(app.getSystemService(CompanionDeviceManager::class.java))

    private fun text(id: Int) = compose.onNodeWithText(app.getString(id))

    @Test
    fun `first start asks for permissions one after the other and starts nothing`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            text(R.string.status_setup).assertIsDisplayed()
            text(R.string.step_bluetooth).assertIsDisplayed().assertHeightIsAtLeast(56.dp)
            text(R.string.step_location).assertIsDisplayed()
            text(R.string.step_background).assertDoesNotExist()
            text(R.string.step_tablet).assertDoesNotExist()
        }
        assertNull(shadowOf(app).nextStartedService)

        shadowOf(app).grantPermissions(BLUETOOTH_CONNECT, ACCESS_FINE_LOCATION)
        ActivityScenario.launch(MainActivity::class.java).use {
            text(R.string.step_bluetooth).assertDoesNotExist()
            text(R.string.step_location).assertDoesNotExist()
            text(R.string.step_background).assertIsDisplayed()
        }
    }

    @Test
    fun `phone's maker decides what is said about background kills, and where the button leads`() {
        ShadowBuild.setManufacturer("Xiaomi")
        ActivityScenario.launch(MainActivity::class.java).use {
            text(R.string.keep_alive_xiaomi).performScrollTo().assertIsDisplayed()
            text(R.string.open_app_info).performScrollTo().assertHeightIsAtLeast(56.dp).performClick()
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(app).nextStartedActivity.action)
        }
    }

    @Test
    fun `tablet is picked from the paired devices with exactly its address`() {
        shadowOf(app).grantPermissions(BLUETOOTH_CONNECT)
        val tablet = adapter.getRemoteDevice("AA:BB:CC:DD:EE:01")
        shadowOf(tablet).setName("MatePad T8")
        shadowOf(tablet).setBondState(BluetoothDevice.BOND_BONDED)
        shadowOf(adapter).setBondedDevices(setOf(tablet))
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("MatePad T8").performScrollTo().performClick()
            compose.waitForIdle()
            val request = companions.lastAssociationRequest
            assertTrue(request.isSingleDevice)
            assertTrue("$request", "AA:BB:CC:DD:EE:01" in "$request")
        }
    }

    @Test
    fun `finished setup says so, watches for the tablet and starts listening`() {
        shadowOf(app).grantPermissions(BLUETOOTH_CONNECT, ACCESS_FINE_LOCATION, ACCESS_BACKGROUND_LOCATION)
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
        companions.addAssociation("AA:BB:CC:DD:EE:01")
        ActivityScenario.launch(MainActivity::class.java).use {
            text(R.string.status_ready).assertIsDisplayed()
            assertEquals("AA:BB:CC:DD:EE:01", companions.lastObservingDevicePresenceDeviceAddress)
        }
        assertEquals(SenderService::class.java.name, shadowOf(app).nextStartedService.component?.className)
    }
}
