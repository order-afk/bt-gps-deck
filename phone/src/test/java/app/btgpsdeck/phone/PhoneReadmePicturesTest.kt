package app.btgpsdeck.phone

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.BLUETOOTH_CONNECT
import android.app.Application
import android.companion.CompanionDeviceManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.PowerManager
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertEquals
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowBuild
import java.io.File

/**
 * Draws the `:phone` bridge status screen into the directory named by `BT_GPS_DECK_IMAGES`.
 * Skipped during normal unit tests and `qa-gate.sh`; `scripts/readme-pictures.sh` sets the variable and runs it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w420dp-h720dp-port-mdpi")
class PhoneReadmePicturesTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun `pictures in English`() = draw("en")

    @Test
    fun `pictures in Turkish`() = draw("tr")

    private fun draw(language: String) {
        val outDir = System.getenv("BT_GPS_DECK_IMAGES")?.takeIf { it.isNotBlank() }?.let(::File)
        Assume.assumeTrue("Set BT_GPS_DECK_IMAGES to generate README screenshots", outDir != null)
        outDir!!.mkdirs()

        RuntimeEnvironment.setQualifiers("+$language")
        ShadowBuild.setManufacturer("Generic")
        ShadowBuild.setBrand("Generic")

        val app: Application = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(BLUETOOTH_CONNECT, ACCESS_FINE_LOCATION, ACCESS_BACKGROUND_LOCATION)
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
        shadowOf(app.getSystemService(CompanionDeviceManager::class.java)).addAssociation("02:00:00:00:00:01")

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var activity: MainActivity
            scenario.onActivity { activity = it }
            compose.waitForIdle()
            compose.runOnUiThread {
                val view = activity.window.decorView
                assertEquals("420x720", "${view.width}x${view.height}")
                val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(picture))
                File(outDir, "phone-$language.png").outputStream().use {
                    picture.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
    }
}
