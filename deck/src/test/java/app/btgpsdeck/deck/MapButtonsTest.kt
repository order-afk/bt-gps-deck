package app.btgpsdeck.deck

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.btgpsdeck.deck.link.PositionSource
import app.btgpsdeck.deck.link.SendingPhone
import app.btgpsdeck.deck.location.TestProviders
import kotlinx.coroutines.MainScope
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
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowToast
import org.robolectric.shadows.ShadowWindowManagerImpl
import java.lang.reflect.Proxy
import java.time.Duration

/** The screen is what the MatePad T8 leaves to a map: 1224x800, with Android's bar next to it. */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [TestProviders::class], qualifiers = "w816dp-h533dp-land-hdpi")
class MapButtonsTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val audio = shadowOf(app.getSystemService(AudioManager::class.java))
    private val realSource = DeckLinkService.findSource
    private val phone = SendingPhone()
    private var service: ServiceController<DeckLinkService>? = null

    private val windows: List<View>
        get() = Shadow.extract<ShadowWindowManagerImpl>(app.getSystemService(WindowManager::class.java)).views

    @Before
    fun setUp() {
        TestProviders.reset()
        ShadowSettings.setCanDrawOverlays(true)
        DeckLinkService.deckVisible.value = false
        DeckLinkService.findSource = { PositionSource("AA", "Poco", phone, needsBluetooth = false) }
    }

    @After
    fun tearDown() {
        end()
        DeckLinkService.deckVisible.value = false
        DeckLinkService.findSource = realSource
    }

    private fun start() {
        app.sendStickyBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_AC),
        )
        service = Robolectric.buildService(DeckLinkService::class.java, Intent()).create().startCommand(0, 1)
        pass(0)
    }

    private fun end() {
        service?.destroy()
        service = null
    }

    private fun pass(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))

    private fun deckIsSeen(seen: Boolean) {
        DeckLinkService.deckVisible.value = seen
        pass(0)
    }

    private fun event(action: String) {
        app.sendBroadcast(Intent(action))
        pass(0)
    }

    private fun button(name: Int) = compose.onNodeWithContentDescription(app.getString(name))

    @Test
    fun `there while the bridge runs and the deck is not seen`() {
        deckIsSeen(true)
        start()
        assertEquals(0, windows.size)
        deckIsSeen(false)
        assertEquals(1, windows.size)
        event(Intent.ACTION_POWER_CONNECTED)
        assertEquals(1, windows.size)
        deckIsSeen(true)
        assertEquals(0, windows.size)
        deckIsSeen(false)
        assertEquals(1, windows.size)
        end()
        assertEquals(0, windows.size)
    }

    @Test
    fun `gone while the screen is off`() {
        start()
        event(Intent.ACTION_SCREEN_OFF)
        assertEquals(0, windows.size)
        event(Intent.ACTION_SCREEN_ON)
        assertEquals(1, windows.size)
    }

    /** The deck is for landscape only. Upright, they would cover what Organic Maps and the launcher show at the bottom. */
    @Test
    fun `gone while the tablet is upright, and back when it is turned back`() {
        fun turn(qualifiers: String) {
            RuntimeEnvironment.setQualifiers(qualifiers)
            service!!.get().onConfigurationChanged(app.resources.configuration)
            pass(0)
        }
        start()
        val bridge = service!!.get()
        assertEquals(1, windows.size)
        turn("w533dp-h816dp-port")
        assertEquals(0, windows.size)
        turn("w816dp-h533dp-land")
        assertEquals(1, windows.size)
        assertFalse(shadowOf(bridge).isStoppedBySelf)
    }

    @Test
    fun `without the permission nothing is shown, and the bridge goes on`() {
        ShadowSettings.setCanDrawOverlays(false)
        start()
        assertEquals(0, windows.size)
        assertFalse(shadowOf(service!!.get()).isStoppedBySelf)

        deckIsSeen(true)
        ShadowSettings.setCanDrawOverlays(true)
        deckIsSeen(false)
        assertEquals(1, windows.size)
    }

    /** Android checks again in the moment of showing, and EMUI has its own rules. */
    @Test
    fun `refusal by the system is a line in the log, not a crash`() {
        val real = app.getSystemService(WindowManager::class.java)
        val refusing = object : ContextWrapper(app) {
            override fun getSystemService(name: String): Any? = if (name != WINDOW_SERVICE) super.getSystemService(name) else {
                Proxy.newProxyInstance(javaClass.classLoader, arrayOf(WindowManager::class.java)) { _, method, args ->
                    if (method.name == "addView") throw WindowManager.BadTokenException("permission denied")
                    method.invoke(real, *args.orEmpty())
                }
            }
        }
        val buttons = MapButtonsWindow(refusing, MainScope())
        buttons.show(true)
        buttons.show(false)
        assertTrue("buttons over the map: refused, permission denied" in app.eventLog().read())
    }

    @Test
    fun `without a chosen phone there is nothing to go back to`() {
        DeckLinkService.findSource = { null }
        start()
        assertEquals(0, windows.size)
    }

    /**
     * What Organic Maps shows in landscape, in dp: at the left at most half of the screen (a place, a route, the search) or the
     * 360 of its guidance, at the right buttons of 48 that begin [edge] from the side. See the table in the Horizon design.
     */
    private fun staysClearOfOrganicMaps(width: Int, edge: Int) {
        start()
        for (name in listOf(R.string.go_home_no_position, R.string.play)) {
            button(name).assertWidthIsAtLeast(56.dp).assertHeightIsAtLeast(56.dp)
        }
        val window = windows.single()
        window.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val place = window.layoutParams as WindowManager.LayoutParams
        val density = app.resources.displayMetrics.density
        val right = width - place.x / density
        val left = right - window.measuredWidth / density
        assertTrue("$left..$right of $width", left >= maxOf(width / 2, 360) + 8 && right <= width - edge - 48 - 8)
        // Its message about a missing map is in the middle of the screen, and ends about 80 below that.
        val top = app.resources.configuration.screenHeightDp - (place.y + window.measuredHeight) / density
        assertTrue("$top", top >= app.resources.configuration.screenHeightDp / 2 + 80)
        assertTrue(place.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertEquals(WindowManager.LayoutParams.WRAP_CONTENT, place.width)
        assertEquals(WindowManager.LayoutParams.WRAP_CONTENT, place.height)
    }

    @Test
    fun `leaves Organic Maps free on the T8, and the map its touches`() = staysClearOfOrganicMaps(816, edge = 8)

    @Test
    @Config(sdk = [29], qualifiers = "w1024dp-h600dp-land-mdpi")
    fun `leaves Organic Maps free on 7 inch`() = staysClearOfOrganicMaps(1024, edge = 8)

    /** From a smallest width of 720 dp on, Organic Maps keeps twice the distance from the edge. */
    @Test
    @Config(sdk = [29], qualifiers = "sw768dp-w1024dp-h768dp-land-mdpi")
    fun `leaves Organic Maps free on 4 to 3`() = staysClearOfOrganicMaps(1024, edge = 16)

    @Test
    @Config(sdk = [29], qualifiers = "sw800dp-w1280dp-h800dp-land-mdpi")
    fun `leaves Organic Maps free on 10 inch`() = staysClearOfOrganicMaps(1280, edge = 16)

    /** With Android's bars at the top and at the side, so Organic Maps takes its layout for less than 400 dp in height. */
    @Test
    @Config(sdk = [29], qualifiers = "w683dp-h387dp-land-hdpi")
    fun `leaves Organic Maps free on a small screen`() = staysClearOfOrganicMaps(683, edge = 8)

    @Test
    fun `home leads to the home screen of the deck`() {
        start()
        button(R.string.go_home_no_position).performClick()
        val started = shadowOf(app).nextStartedActivity
        assertEquals(MainActivity::class.java.name, started.component!!.className)
        assertEquals(MainActivity.ACTION_HOME, started.action)
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun `sign on the home button whenever the map gets no position`() {
        start()
        button(R.string.go_home_no_position).assertExists()
        phone.sendPosition()
        pass(1)
        button(R.string.go_home).assertExists()
        pass(5) // Late, but the map still goes by it.
        button(R.string.go_home).assertExists()
        pass(5)
        button(R.string.go_home_no_position).assertExists()
    }

    @Test
    fun `music is paused and resumed`() {
        audio.setActivePlaybackConfigurationsFor(listOf(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()), true)
        start()
        button(R.string.pause).performClick()
        pass(0)
        assertEquals(listOf(KeyEvent.KEYCODE_MEDIA_PAUSE), audio.dispatchedMediaKeyEvents.map { it.keyCode }.distinct())
        audio.setActivePlaybackConfigurationsFor(emptyList(), true)
        pass(1)
        button(R.string.play).performClick()
        pass(0)
        assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY, audio.dispatchedMediaKeyEvents.last().keyCode)
    }

    @Test
    fun `radio that was started last has the button, and is opened if it takes no keys`() {
        val main = ComponentName("com.maker.fmradio", "Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(main)
        shadowOf(app.packageManager).getInternalMutablePackageInfo(main.packageName).applicationInfo!!.nonLocalizedLabel = "FM Radyo"
        val launcher = IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        shadowOf(app.packageManager).addIntentFilterForActivity(main, launcher)
        app.getSharedPreferences("music", Context.MODE_PRIVATE).edit().putString("radio", main.packageName).commit()
        start()
        button(R.string.play).assertExists() // Music, as before.
        deckIsSeen(true)
        app.getSharedPreferences("music", Context.MODE_PRIVATE).edit().putBoolean("radio_last", true).commit()
        deckIsSeen(false)
        button(R.string.open_app).performClick()
        assertEquals(main.packageName, shadowOf(app).nextStartedActivity.`package`)

        deckIsSeen(true)
        val keys = ComponentName(main.packageName, "Keys")
        shadowOf(app.packageManager).addReceiverIfNotPresent(keys)
        shadowOf(app.packageManager).addIntentFilterForReceiver(keys, IntentFilter(Intent.ACTION_MEDIA_BUTTON))
        deckIsSeen(false)
        shadowOf(app).clearBroadcastIntents()
        button(R.string.play_or_pause).performClick()
        pass(0)
        val events = shadowOf(app).broadcastIntents.filter { it.action == Intent.ACTION_MEDIA_BUTTON }
        assertEquals(listOf(keys, keys), events.map { it.component })
        assertNull(ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun `play without a player is a message, and the map stays in front`() {
        start()
        button(R.string.play).performClick()
        button(R.string.pause).assertExists()
        pass(5)
        assertEquals(app.getString(R.string.music_nothing_over_map), ShadowToast.getTextOfLatestToast())
        assertNull(shadowOf(app).nextStartedActivity)

        ShadowToast.reset()
        button(R.string.play).performClick()
        deckIsSeen(true) // The driver went home meanwhile, and sees it there.
        pass(5)
        assertNull(ShadowToast.getTextOfLatestToast())
    }
}
