package app.btgpsdeck.deck

import android.Manifest.permission.BLUETOOTH_CONNECT
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.Application
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.core.view.allViews
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import app.btgpsdeck.deck.link.PhoneChoice
import app.btgpsdeck.deck.link.PositionSource
import app.btgpsdeck.deck.link.SendingPhone
import app.btgpsdeck.deck.location.TestProviders
import app.btgpsdeck.deck.music.MusicAccess
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowTextToSpeech
import org.robolectric.shadows.ShadowToast
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [TestProviders::class])
class MainActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val adapter: BluetoothAdapter = app.getSystemService(BluetoothManager::class.java).adapter

    @Before
    fun setUp() {
        MainActivity.background = Dispatchers.Unconfined
        TestProviders.reset()
        shadowOf(adapter).setEnabled(true)
        shadowOf(app).grantPermissions(BLUETOOTH_CONNECT)
    }

    @After
    fun tearDown() {
        MainActivity.background = Dispatchers.IO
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
            button(R.string.setup_phone_button).performClick()
            compose.onNodeWithText("Poco").assertHeightIsAtLeast(56.dp).performClick()
            text(app.getString(R.string.item_done, app.getString(R.string.setup_phone))).assertIsDisplayed()
        }
        assertEquals(DeckLinkService::class.java.name, shadowOf(app).nextStartedService.component?.className)

        ActivityScenario.launch(MainActivity::class.java).use {
            sign(R.string.everything).performClick()
            compose.onNodeWithText("settings missing", substring = true).performClick()
            text(app.getString(R.string.chosen_phone, "Poco")).performScrollTo()
            button(R.string.change_phone).performClick()
            text("Poco").assertIsDisplayed()
        }
        assertEquals(DeckLinkService::class.java.name, shadowOf(app).nextStartedService.component?.className)
    }

    @Test
    fun `bridge that has ended does not claim to be searching, and one tap starts it again`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(app).clearStartedServices()
            compose.onNodeWithText(app.getString(R.string.signal_no_link)).assertDoesNotExist()
            sign(R.string.connect).performClick()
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
    fun `on the charger the screen stays on for two minutes while the phone is looked for`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_PLUGGED, 1))
        val service = Robolectric.buildService(DeckLinkService::class.java, Intent()).create().startCommand(0, 1)
        ActivityScenario.launch(MainActivity::class.java).use {
            fun keptOn(): Boolean {
                compose.waitForIdle()
                var on = false
                it.onActivity { activity -> on = activity.window.decorView.allViews.any(View::getKeepScreenOn) }
                return on
            }
            compose.mainClock.advanceTimeBy(118_000)
            assertEquals(true, keptOn())
            compose.mainClock.advanceTimeBy(4000)
            assertEquals(false, keptOn())

            // The next drive, with the deck still in front.
            for (action in listOf(Intent.ACTION_POWER_DISCONNECTED, Intent.ACTION_POWER_CONNECTED)) {
                app.sendBroadcast(Intent(action))
                shadowOf(Looper.getMainLooper()).idle()
                compose.waitForIdle()
            }
            assertNull(DeckLinkService.tablet.value.parkSeconds)
            assertEquals(true, keptOn())
        }
        service.destroy()
    }

    @Test
    fun `without a paired phone it says what to do`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            button(R.string.setup_phone_button).performClick()
            text(app.getString(R.string.no_paired_phone)).assertIsDisplayed()
            button(R.string.setup_bluetooth_button).performClick()
            assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, shadowOf(app).nextStartedActivity.action)
        }
    }

    @Test
    fun `phone that was paired in the settings is in the list on return`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            button(R.string.setup_phone_button).performClick()
            it.moveToState(Lifecycle.State.CREATED)
            shadowOf(adapter).setBondedDevices(setOf(pair("AA:BB:CC:DD:EE:01", "Poco")))
            it.moveToState(Lifecycle.State.RESUMED)
            text("Poco").assertIsDisplayed()
        }
    }

    @Test
    fun `first start shows every setting as done or missing, each with a way to put it right`() {
        // Android's own default, unlike Robolectric's.
        shadowOf(app.getSystemService(AppOpsManager::class.java)).setMode(
            AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), app.packageName, AppOpsManager.MODE_ERRORED,
        )
        ActivityScenario.launch(MainActivity::class.java).use {
            val done = listOf(R.string.setup_bluetooth, R.string.setup_location)
            val missing = mapOf(
                R.string.setup_phone to R.string.setup_phone_button,
                R.string.setup_mock to R.string.setup_developer_button,
                R.string.setup_maps to R.string.setup_maps_button,
                R.string.setup_battery to R.string.setup_battery_button,
            )
            for (item in done) text(app.getString(R.string.item_done, app.getString(item))).performScrollTo()
            for ((item, fix) in missing) {
                text(app.getString(R.string.item_missing, app.getString(item))).performScrollTo()
                button(fix)
            }
            text(app.getString(R.string.item_checking, voice())).performScrollTo()
            // Robolectric is no known brand, so it gets the general words.
            text(app.getString(R.string.keep_alive_other)).performScrollTo()
            text(app.getString(R.string.setup_keep_alive_radio)).performScrollTo()
            compose.onAllNodesWithText(app.getString(R.string.setup_restricted_button)).onFirst().performScrollTo().performClick()
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(app).nextStartedActivity.action)

            button(R.string.setup_battery_button).performClick()
            assertEquals(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, shadowOf(app).nextStartedActivity.action,
            )
        }
    }

    @Test
    fun `speech engine without Turkish is explained as soon as it answers`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForIdle()
            shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(TextToSpeech.SUCCESS)
            val missing = app.getString(R.string.item_missing, voice())
            compose.waitUntil(5000) { compose.onAllNodesWithText(missing).fetchSemanticsNodes().isNotEmpty() }
            button(R.string.setup_voice_button).performClick()
            assertEquals("com.android.settings.TTS_SETTINGS", shadowOf(app).nextStartedActivity.action)
            button(R.string.setup_voice_install)
        }
    }

    /** The one that the setup asks for, on a tablet with [language] as the name of its own. */
    private fun voice(language: String = "English") = app.getString(R.string.setup_voice, language)

    @Test
    fun `setup names the voice and the maker of the tablet, in Turkish on a Turkish one`() {
        RuntimeEnvironment.setQualifiers("+tr")
        ShadowBuild.setManufacturer("HUAWEI")
        ActivityScenario.launch(MainActivity::class.java).use {
            text("Bakılıyor: Türkçe ses").performScrollTo()
            text(app.getString(R.string.keep_alive_huawei)).performScrollTo()
            button(R.string.setup_keep_alive_button).performClick()
            assertEquals(Settings.ACTION_SETTINGS, shadowOf(app).nextStartedActivity.action)
        }
    }

    @Test
    fun `tablet in a language without texts of its own gets English, and is asked for its own voice`() {
        RuntimeEnvironment.setQualifiers("+de")
        ActivityScenario.launch(MainActivity::class.java).use {
            text("Checking: German voice").performScrollTo()
        }
    }

    @Test
    fun `setting changed in a dialog or in the notification shade shows at once`() {
        TestProviders.locationOn = false
        ActivityScenario.launch(MainActivity::class.java).use {
            text(app.getString(R.string.item_missing, app.getString(R.string.setup_battery))).assertExists()
            shadowOf(app.getSystemService(PowerManager::class.java))
                .setIgnoringBatteryOptimizations(app.packageName, true)
            TestProviders.locationOn = true
            // Neither of the two stops the activity, so there is no onStart afterwards.
            it.onActivity { activity -> activity.onWindowFocusChanged(true) }
            for (item in listOf(R.string.setup_battery, R.string.setup_location)) {
                text(app.getString(R.string.item_done, app.getString(item))).assertExists()
            }
        }
    }

    @Test
    fun `tap on the alert leads to the setup, whatever was open`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        ActivityScenario.launch(MainActivity::class.java).use {
            sign(R.string.add_place).performClick()
            it.onActivity { activity ->
                InstrumentationRegistry.getInstrumentation()
                    .callActivityOnNewIntent(activity, Intent(MainActivity.ACTION_SETUP))
            }
            button(R.string.setup_maps_button)
        }
        val closed = Intent(app, MainActivity::class.java).setAction(MainActivity.ACTION_SETUP)
        ActivityScenario.launch<MainActivity>(closed).use { button(R.string.setup_maps_button) }
    }

    @Test
    fun `settings page that this tablet does not have is a message, not a crash`() {
        shadowOf(app).checkActivities(true)
        ActivityScenario.launch(MainActivity::class.java).use {
            button(R.string.setup_battery_button).performClick()
            compose.waitForIdle()
            assertEquals(app.getString(R.string.cannot_open), ShadowToast.getTextOfLatestToast())
        }
    }

    @Test
    fun `missing setting is named on the main screen and leads back to the setup`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        TestProviders.locationOn = false
        installOrganicMaps()
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText(app.getString(R.string.missing_count, 1)).performClick()
            compose.onNodeWithText(app.getString(R.string.setup_location), substring = true)
                .assertHeightIsAtLeast(120.dp).performClick()
            text(app.getString(R.string.item_missing, app.getString(R.string.setup_location))).assertExists()
            it.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
            isAtHome()
        }
    }

    @Test
    fun `map button without a map leads to the setup`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        val service = Robolectric.buildService(DeckLinkService::class.java, Intent()).create().startCommand(0, 1)
        ActivityScenario.launch(MainActivity::class.java).use {
            sign(R.string.open_map).performClick()
            button(R.string.setup_maps_button)
        }
        service.destroy()
    }

    @Test
    fun `place typed the Turkish way is saved, opened with one tap and removed`() {
        installOrganicMaps()
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        ActivityScenario.launch(MainActivity::class.java).use {
            sign(R.string.add_place).performClick()
            field(R.string.place_name).assertTextContains(app.getString(R.string.home))
            field(R.string.place_coordinates).performTextInput("41,28")
            button(R.string.save_place).performClick()
            text(app.getString(R.string.coordinates_wrong)).performScrollTo()
            field(R.string.place_coordinates).performTextReplacement("41,0082 28,9784")
            button(R.string.save_place).performClick()
            button(R.string.back).performClick()

            text(app.getString(R.string.home)).assertHeightIsAtLeast(120.dp).performClick()
            assertEquals("geo:41.0082,28.9784?q=41.0082,28.9784(${app.getString(R.string.home)})", shadowOf(app).nextStartedActivity.dataString)

            sign(R.string.everything).performClick()
            sign(R.string.edit_places).performClick()
            // Suggested again, it would replace the home that is already there.
            field(R.string.place_name).assert(hasText(app.getString(R.string.home)).not())
            text(app.getString(R.string.remove_place, app.getString(R.string.home))).performScrollTo().performClick()
            button(R.string.back).performClick()
            text(app.getString(R.string.home)).assertDoesNotExist()
        }
    }

    @Test
    fun `present position can be saved only while there is one`() {
        val phone = SendingPhone()
        val realSource = DeckLinkService.findSource
        DeckLinkService.findSource = { PositionSource("AA", "Poco", phone) }
        val service = Robolectric.buildService(DeckLinkService::class.java, Intent()).create().startCommand(0, 1)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                sign(R.string.add_place).performClick()
                text(app.getString(R.string.no_position)).performScrollTo()
                text(app.getString(R.string.use_position)).assertDoesNotExist()
                phone.sendPosition()
                button(R.string.use_position).performClick()
                field(R.string.place_coordinates).assertTextContains("41.0082,28.9784")
            }
        } finally {
            service.destroy()
            DeckLinkService.findSource = realSource
        }
    }

    private fun plugIn() {
        app.sendBroadcast(Intent(Intent.ACTION_POWER_CONNECTED))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `power that returns starts the bridge again while the deck is on the screen, and only then`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(app).clearStartedServices()
            plugIn()
            assertEquals(DeckLinkService::class.java.name, shadowOf(app).nextStartedService.component?.className)
            it.moveToState(Lifecycle.State.CREATED)
            plugIn()
            assertNull(shadowOf(app).nextStartedService)
        }
    }

    @Test
    fun `can be chosen as the home app, where home leads to the deck and back leads nowhere`() {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addCategory(Intent.CATEGORY_DEFAULT)
        assertEquals(
            MainActivity::class.java.name,
            app.packageManager.queryIntentActivities(home, 0).single { it.activityInfo.packageName == app.packageName }
                .activityInfo.name,
        )
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        ActivityScenario.launch<MainActivity>(home.setClass(app, MainActivity::class.java)).use {
            sign(R.string.everything).performClick()
            it.onActivity { activity ->
                InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(activity, home)
            }
            isAtHome()
            it.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
            isAtHome()
            assertEquals(Lifecycle.State.RESUMED, it.state)
        }
    }

    @Test
    fun `button over the map leads to the home screen, whatever was open`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue(DeckLinkService.deckVisible.value)
            sign(R.string.everything).performClick()
            it.moveToState(Lifecycle.State.CREATED)
            assertFalse("the buttons are for now", DeckLinkService.deckVisible.value)
            it.moveToState(Lifecycle.State.RESUMED)
            it.onActivity { activity ->
                val home = Intent(app, MainActivity::class.java).setAction(MainActivity.ACTION_HOME)
                InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(activity, home)
            }
            isAtHome()
        }
    }

    @Test
    fun `page with everything leads to the settings of the tablet, the apps, and home`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        installOrganicMaps()
        ActivityScenario.launch(MainActivity::class.java).use {
            sign(R.string.everything).performClick()
            sign(R.string.tablet_settings).performClick()
            assertEquals(Settings.ACTION_SETTINGS, shadowOf(app).nextStartedActivity.action)

            openApps()
            text("Harita uygulaması").assertHeightIsAtLeast(120.dp).performClick()
            assertEquals(ComponentName("app.organicmaps", "Main"), shadowOf(app).nextStartedActivity.component)
            it.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
            sign(R.string.apps)
            sign(R.string.go_home).performClick()
            isAtHome()
        }
    }

    @Test
    fun `app that was removed while the list was open is a message, not a crash`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        installOrganicMaps()
        ActivityScenario.launch(MainActivity::class.java).use {
            sign(R.string.everything).performClick()
            openApps()
            shadowOf(app).checkActivities(true)
            shadowOf(app.packageManager).removePackage("app.organicmaps")
            text("Harita uygulaması").performClick()
            compose.waitForIdle()
            assertEquals(app.getString(R.string.cannot_open_app), ShadowToast.getTextOfLatestToast())
        }
    }

    @Test
    fun `apps list refreshes when returning to the deck while Screen_APPS stays open`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        installOrganicMaps()
        ActivityScenario.launch(MainActivity::class.java).use {
            sign(R.string.everything).performClick()
            openApps()
            text("Harita uygulaması").assertIsDisplayed()

            it.moveToState(Lifecycle.State.CREATED)
            val extra = ComponentName("com.example.extra", "Main")
            val launcher = IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
            shadowOf(app.packageManager).addActivityIfNotPresent(extra).nonLocalizedLabel = "Extra App"
            shadowOf(app.packageManager).addIntentFilterForActivity(extra, launcher)
            it.moveToState(Lifecycle.State.RESUMED)
            compose.waitUntil(5000) { compose.onAllNodesWithText("Extra App").fetchSemanticsNodes().isNotEmpty() }
            text("Extra App").assertIsDisplayed()

            it.moveToState(Lifecycle.State.CREATED)
            shadowOf(app.packageManager).clearIntentFilterForActivity(extra)
            shadowOf(app.packageManager).removePackage(extra.packageName)
            it.moveToState(Lifecycle.State.RESUMED)
            compose.waitUntil(5000) { compose.onAllNodesWithText("Extra App").fetchSemanticsNodes().isEmpty() }
            text("Harita uygulaması").assertIsDisplayed()
        }
    }

    private fun openApps() {
        sign(R.string.apps).performClick()
        // They are looked up in the background.
        compose.waitUntil(5000) { compose.onAllNodesWithText("Harita uygulaması").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `countdown for parking covers every screen for driving`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_PLUGGED, 1))
        val service = Robolectric.buildService(DeckLinkService::class.java, Intent()).create().startCommand(0, 1)
        ActivityScenario.launch(MainActivity::class.java).use {
            for (open in listOf({}, { sign(R.string.everything).performClick(); Unit }, { sign(R.string.apps).performClick(); Unit })) {
                open()
                app.sendBroadcast(Intent(Intent.ACTION_POWER_DISCONNECTED))
                shadowOf(Looper.getMainLooper()).idle()
                compose.waitForIdle()
                text(app.getString(R.string.parking)).assertIsDisplayed()
                sign(R.string.keep_on)
                plugIn()
                compose.waitForIdle()
                text(app.getString(R.string.parking)).assertDoesNotExist()
            }
            sign(R.string.go_home)
        }
        service.destroy()
    }

    @Test
    fun `driver gets the whole screen, and the setup keeps Android's bars`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        ActivityScenario.launch(MainActivity::class.java).use {
            fun barsHidden(): Boolean {
                compose.waitForIdle()
                var hidden = false
                it.onActivity { activity -> hidden = areBarsHidden(activity.window.decorView) }
                return hidden
            }
            assertTrue(barsHidden())
            sign(R.string.everything).performClick()
            assertTrue(barsHidden())
            compose.onNodeWithText("settings missing", substring = true).performClick()
            assertFalse(barsHidden())
            button(R.string.done).performClick()
            assertTrue(barsHidden())
        }
    }

    @Suppress("DEPRECATION") // On Android 10, where the T8 is, the old flags are what counts.
    private fun areBarsHidden(view: View): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return !view.rootWindowInsets.isVisible(WindowInsets.Type.statusBars()) &&
                !view.rootWindowInsets.isVisible(WindowInsets.Type.navigationBars())
        }
        val flags = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        return view.systemUiVisibility and flags == flags
    }

    private fun pressedKeys() = shadowOf(app.getSystemService(AudioManager::class.java)).dispatchedMediaKeyEvents
        .filter { it.action == KeyEvent.ACTION_DOWN }.map { it.keyCode }

    private fun letPass(seconds: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(seconds, TimeUnit.SECONDS)
        compose.waitForIdle()
    }

    @Test
    fun `music is commanded from the home screen and from its own`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithContentDescription(app.getString(R.string.next_song)).assertHeightIsAtLeast(120.dp).performClick()
            sign(R.string.music).performClick()
            sign(R.string.next_song).performClick()
            sign(R.string.previous_song).performClick()
            val skips = listOf(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            assertEquals(skips, pressedKeys())
            text(app.getString(R.string.music_name_hint)).assertIsDisplayed()
            it.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
            isAtHome()
            sign(R.string.everything).performClick()
            sign(R.string.music).performClick()
            sign(R.string.play)
            sign(R.string.go_home).performClick()
            isAtHome()
        }
    }

    @Test
    fun `play without a player leads to the apps, but not somebody who has moved on`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        ActivityScenario.launch(MainActivity::class.java).use {
            sign(R.string.music).performClick()
            sign(R.string.play).performClick()
            text(app.getString(R.string.music_starting)).assertIsDisplayed()
            sign(R.string.go_home).performClick()
            letPass(seconds = 5)
            isAtHome()
            assertNull(ShadowToast.getTextOfLatestToast())

            compose.onNodeWithContentDescription(app.getString(R.string.play)).performClick()
            it.moveToState(Lifecycle.State.CREATED) // The map was opened meanwhile.
            letPass(seconds = 5)
            it.moveToState(Lifecycle.State.RESUMED)
            isAtHome()

            compose.onNodeWithContentDescription(app.getString(R.string.play)).performClick()
            letPass(seconds = 5)
            assertEquals(app.getString(R.string.music_nothing), ShadowToast.getTextOfLatestToast())
            compose.onNodeWithContentDescription(app.getString(R.string.play)).assertDoesNotExist()
            sign(R.string.go_home)
        }
    }

    @Test
    fun `music app can be chosen in the setup, and opens when it does not start by itself`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        installOrganicMaps()
        val main = ComponentName("org.fossify.musicplayer", "Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(main).nonLocalizedLabel = "Fossify Müzik"
        shadowOf(app.packageManager).getInternalMutablePackageInfo(main.packageName).applicationInfo!!.nonLocalizedLabel = "Fossify Müzik"
        val launcher = IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        shadowOf(app.packageManager).addIntentFilterForActivity(main, launcher)
        val keys = ComponentName(main.packageName, "Keys")
        shadowOf(app.packageManager).addReceiverIfNotPresent(keys)
        shadowOf(app.packageManager).addIntentFilterForReceiver(keys, IntentFilter(Intent.ACTION_MEDIA_BUTTON))

        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).setAction(MainActivity.ACTION_SETUP)).use {
            text(app.getString(R.string.player_now, app.getString(R.string.player_automatic))).performScrollTo()
            button(R.string.player_choose).performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("Fossify Müzik").fetchSemanticsNodes().isNotEmpty() }
            text("Harita uygulaması").assertDoesNotExist()
            button(R.string.player_show_all).performClick()
            text("Harita uygulaması").performScrollTo()
            text("Fossify Müzik").performScrollTo().performClick()
            text(app.getString(R.string.player_now, "Fossify Müzik")).performScrollTo()
            button(R.string.done).performClick()

            text("Fossify Müzik").assertIsDisplayed()
            compose.onNodeWithContentDescription(app.getString(R.string.play)).performClick()
            letPass(seconds = 9)
            assertEquals(main.packageName, shadowOf(app).nextStartedActivity.`package`)
            assertEquals(app.getString(R.string.music_not_started, "Fossify Müzik"), ShadowToast.getTextOfLatestToast())
        }
    }

    @Test
    fun `radio app is chosen in the setup next to the music, opened from its screen, and may be removed`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        // Takes no keys, as the radio of a tablet's maker may do.
        val main = ComponentName("com.maker.fmradio", "Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(main).nonLocalizedLabel = "FM Radyo"
        val launcher = IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        shadowOf(app.packageManager).addIntentFilterForActivity(main, launcher)
        shadowOf(app.packageManager).getInternalMutablePackageInfo(main.packageName).applicationInfo!!.nonLocalizedLabel = "FM Radyo"
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).setAction(MainActivity.ACTION_SETUP)).use {
            text(app.getString(R.string.radio_now, app.getString(R.string.radio_none))).performScrollTo()
            button(R.string.done).performClick()
            sign(R.string.everything).performClick()
            text(app.getString(R.string.radio)).assertDoesNotExist()
            compose.onNode(hasText("issing", substring = true)).performClick()

            button(R.string.radio_choose).performClick()
            button(R.string.player_show_all).performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("FM Radyo").fetchSemanticsNodes().isNotEmpty() }
            text("FM Radyo").performScrollTo().performClick()
            text(app.getString(R.string.radio_now, "FM Radyo")).performScrollTo()
            text(app.getString(R.string.player_now, app.getString(R.string.player_automatic))).performScrollTo()

            button(R.string.done).performClick()
            sign(R.string.music) // Nothing was started yet, so the place is the music's.
            sign(R.string.everything).performClick()
            sign(R.string.radio).performClick()
            text(app.getString(R.string.radio_only_open)).assertIsDisplayed()
            shadowOf(app).clearNextStartedActivities()
            text(app.getString(R.string.open_named_app, "FM Radyo")).performClick()
            assertEquals(main.packageName, shadowOf(app).nextStartedActivity.`package`)
            sign(R.string.go_home).performClick()
            text("FM Radyo").assertIsDisplayed()
            compose.onNodeWithContentDescription(app.getString(R.string.open_app)).performClick()
            assertEquals(main.packageName, shadowOf(app).nextStartedActivity.`package`)

            text("FM Radyo").performClick()
            it.moveToState(Lifecycle.State.CREATED)
            shadowOf(app.packageManager).clearIntentFilterForActivity(main)
            shadowOf(app.packageManager).removePackage(main.packageName)
            it.moveToState(Lifecycle.State.RESUMED)
            isAtHome()
            assertEquals(app.getString(R.string.radio_removed), ShadowToast.getTextOfLatestToast())
            sign(R.string.music)
        }
    }

    @Test
    fun `names of songs and the brightness are offered in the setup, and are never missing`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        val ops = shadowOf(app.getSystemService(AppOpsManager::class.java))
        fun mayWrite(mode: Int) = ops.setMode(AppOpsManager.OPSTR_WRITE_SETTINGS, Process.myUid(), app.packageName, mode)
        mayWrite(AppOpsManager.MODE_ERRORED)
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).setAction(MainActivity.ACTION_SETUP)).use {
            button(R.string.setup_songs_button).performClick()
            assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, shadowOf(app).nextStartedActivity.action)
            button(R.string.setup_brightness_button).performClick()
            assertEquals(Settings.ACTION_MANAGE_WRITE_SETTINGS, shadowOf(app).nextStartedActivity.action)

            it.moveToState(Lifecycle.State.CREATED)
            shadowOf(app.getSystemService(NotificationManager::class.java))
                .setNotificationListenerAccessGranted(MusicAccess.component(app), true)
            mayWrite(AppOpsManager.MODE_ALLOWED)
            it.moveToState(Lifecycle.State.RESUMED)
            for (name in listOf(R.string.setup_songs, R.string.setup_brightness)) {
                text(app.getString(R.string.item_done, app.getString(name))).performScrollTo()
            }
        }
    }

    @Test
    fun `buttons over the map are offered in the setup, and are never missing`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).setAction(MainActivity.ACTION_SETUP)).use {
            button(R.string.setup_buttons_button).performClick()
            val page = shadowOf(app).nextStartedActivity
            assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, page.action)
            assertEquals("package:${app.packageName}", page.dataString)

            it.moveToState(Lifecycle.State.CREATED)
            ShadowSettings.setCanDrawOverlays(true)
            it.moveToState(Lifecycle.State.RESUMED)
            text(app.getString(R.string.item_done, app.getString(R.string.setup_buttons))).performScrollTo()
            text(app.getString(R.string.setup_buttons_button)).assertDoesNotExist()
        }
    }

    private fun hints() = compose.onAllNodesWithText(app.getString(R.string.setup_restricted_help)).fetchSemanticsNodes().size

    @Test
    fun `way past Android's restricted settings is explained only where this Android has them`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).setAction(MainActivity.ACTION_SETUP)).use {
            compose.waitForIdle()
            // From Android 13 on for the names of songs, and from Android 15 on for the buttons over the map too.
            val expected = when {
                Build.VERSION.SDK_INT >= 35 -> 2
                Build.VERSION.SDK_INT >= 33 -> 1
                else -> 0
            }
            assertEquals(expected, hints())
            if (expected == 0) return
            compose.onAllNodesWithText(app.getString(R.string.setup_restricted_button)).onFirst()
                .performScrollTo().assertHeightIsAtLeast(56.dp).performClick()
            val page = shadowOf(app).nextStartedActivity
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, page.action)
            assertEquals("package:${app.packageName}", page.dataString)

            it.moveToState(Lifecycle.State.CREATED)
            shadowOf(app.getSystemService(NotificationManager::class.java))
                .setNotificationListenerAccessGranted(MusicAccess.component(app), true)
            ShadowSettings.setCanDrawOverlays(true)
            it.moveToState(Lifecycle.State.RESUMED)
            compose.waitForIdle()
            assertEquals("nothing left to unlock", 0, hints())
        }
    }

    @Test
    @Config(sdk = [31, 33, 35])
    fun `without the permission that Android 12 introduced it asks, and no service starts`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        shadowOf(app).denyPermissions(BLUETOOTH_CONNECT)
        ActivityScenario.launch(MainActivity::class.java).use {
            text(app.getString(R.string.bluetooth_permission)).assertIsDisplayed()
            button(R.string.allow)
            assertNull(shadowOf(app).nextStartedService)

            it.moveToState(Lifecycle.State.CREATED)
            shadowOf(app).grantPermissions(BLUETOOTH_CONNECT)
            it.moveToState(Lifecycle.State.RESUMED)
            isAtHome()
        }
        assertEquals(DeckLinkService::class.java.name, shadowOf(app).nextStartedService.component?.className)
    }

    @Test
    fun `log and setup tell what is known about the tablet`() {
        PhoneChoice(app).save("AA:BB:CC:DD:EE:01", "Poco")
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_TEMPERATURE, 314))
        shadowOf(app.getSystemService(ActivityManager::class.java)).setIsLowRamDevice(true)
        val service = Robolectric.buildService(DeckLinkService::class.java, Intent()).create().startCommand(0, 1)
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).setAction(MainActivity.ACTION_SETUP)).use {
            shadowOf(Looper.getMainLooper()).idle()
            text(app.getString(R.string.tablet_temperature, 31)).performScrollTo()
            assertTrue(app.eventLog().read(), Regex("tablet: \\d+x\\d+, \\d+ dpi, font 1.0, low memory: true, over other apps: false") in app.eventLog().read())
        }
        service.destroy()
    }

    private fun text(text: String) = compose.onNodeWithText(text)

    private fun button(id: Int) = text(app.getString(id)).performScrollTo().assertHeightIsAtLeast(56.dp)

    /** No bridge runs in most of these tests, and the home screen is the one that offers to start it. */
    private fun isAtHome() = sign(R.string.connect)

    /** On a screen for driving, where nothing may have to be scrolled for, and `dp` are 800ths of the height. */
    private fun sign(id: Int) = text(app.getString(id)).assertIsDisplayed().assertHeightIsAtLeast(120.dp)

    private fun field(label: Int) =
        compose.onNodeWithContentDescription(app.getString(label)).performScrollTo().assertHeightIsAtLeast(56.dp)

    private fun installOrganicMaps() {
        val main = ComponentName("app.organicmaps", "Main")
        val launcher = IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        shadowOf(app.packageManager).addActivityIfNotPresent(main).nonLocalizedLabel = "Harita uygulaması"
        shadowOf(app.packageManager).addIntentFilterForActivity(main, launcher)
    }
}
