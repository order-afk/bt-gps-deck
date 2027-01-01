package app.btgpsdeck.radio

import androidx.compose.ui.test.performScrollTo
import android.provider.Settings
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.media3.session.MediaLibraryService
import androidx.test.core.app.ActivityScenario
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild
import org.robolectric.annotation.GraphicsMode

/** 1280x800 px, like the T8. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], qualifiers = "tr-w816dp-h533dp-land-hdpi")
class MainActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private val app: Application = RuntimeEnvironment.getApplication()

    private val stream = FakeStream()
    private val realInternet = RadioService.internetOf
    private lateinit var service: ServiceController<RadioService>

    /** The screen talks to the real service. */
    @Before
    fun setUp() {
        app.keepOnly(station("a"), station("b"))
        RadioService.streamOf = { stream }
        RadioService.internetOf = { FakeInternet() }
        service = Robolectric.buildService(RadioService::class.java).create()
        shadowOf(app).setComponentNameAndServiceForBindService(
            ComponentName(app, RadioService::class.java), service.get().onBind(Intent(MediaLibraryService.SERVICE_INTERFACE)),
        )
    }

    @After
    fun tearDown() {
        service.destroy()
        RadioService.streamOf = { ExoStream(it) }
        RadioService.internetOf = realInternet
        MainActivity.browser = RadioBrowser()
    }

    @Test
    fun `search, add, sort and remove, and nothing of it is left once it is out of sight`() {
        val answer = """[{"stationuuid":"c","name":"Kral","url":"http://c","url_resolved":"http://c","bitrate":128,"hls":0,"countrycode":"TR"}]"""
        LocalServer { _, out ->
            out.write("HTTP/1.1 200 OK\r\nContent-Length: ${answer.length}\r\n\r\n$answer".toByteArray())
        }.use { server ->
            MainActivity.browser = RadioBrowser { listOf(server.url) }
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            for (name in listOf("Radyo a: aşağı", "Radyo b: yukarı", "Radyo b: sil", "Çal")) {
                compose.onNodeWithContentDescription(name).assertIsDisplayed().assertHeightIsAtLeast(56.dp).assertWidthIsAtLeast(56.dp)
            }
            compose.onNodeWithContentDescription("İstasyonun adı").performTextInput("kral")
            compose.onNode(hasText("Ara") and hasClickAction()).assertHeightIsAtLeast(56.dp).performClick()
            compose.waitUntil(5000) { compose.onAllNodes(hasText("Kral")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Kral: ekle").performClick()
            compose.onNodeWithContentDescription("Kral: ekli").assertIsDisplayed()
            compose.onNodeWithContentDescription("Radyo a: aşağı").performClick()
            compose.onNodeWithContentDescription("Radyo a: sil").performClick()
            compose.waitForIdle()
            assertEquals(listOf("b", "c"), app.favorites.stations.value.map { it.id })
            assertEquals(1, compose.onAllNodes(hasContentDescription("Radyo b: aşağı")).fetchSemanticsNodes().size)

            var screen: MainActivity? = null
            scenario.onActivity { screen = it }
            scenario.moveToState(Lifecycle.State.CREATED)
            assertTrue("no screen stays in memory behind the deck", screen!!.isFinishing)
        }
    }

    @Test
    fun `station is played from the list, and the screen says so`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText(app.getString(R.string.off)).assertIsDisplayed()
            compose.onNodeWithText("Radyo b").performClick()
            compose.waitForIdle()
            assertEquals("b", stream.open.single().station.id)
            compose.onNodeWithText("Bağlanıyor: Radyo b").assertIsDisplayed()
            compose.runOnUiThread { stream.open.single().onSound(true) }
            compose.onNodeWithText("Çalıyor: Radyo b").assertIsDisplayed()
            compose.runOnUiThread { stream.open.single().end.complete(Failure.REFUSED) }
            compose.onNodeWithText("Radyo b cevap vermiyor. Yeniden deneniyor.").assertIsDisplayed()
            compose.onNodeWithContentDescription("Duraklat").performClick()
            compose.onNodeWithText(app.getString(R.string.off)).assertIsDisplayed()
        }
    }

    @Test
    @Config(sdk = [29], qualifiers = "en-w816dp-h533dp-land-hdpi")
    fun `screen says in the tablet's language how its maker lets the radio live, and leads there`() {
        ShadowBuild.setManufacturer("samsung")
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText(app.getString(R.string.keep_alive_samsung)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Open settings").performScrollTo().assertHeightIsAtLeast(56.dp).performClick()
            assertEquals(Settings.ACTION_SETTINGS, shadowOf(app).nextStartedActivity.action)
        }
    }

    @Test
    fun `list that cannot be reached is said`() {
        MainActivity.browser = RadioBrowser { emptyList() }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNode(hasText("Ara") and hasClickAction()).performClick()
            compose.waitUntil(5000) { compose.onAllNodes(hasText(app.getString(R.string.search_failed))).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(app.getString(R.string.search_failed)).assertIsDisplayed()
        }
    }
}
