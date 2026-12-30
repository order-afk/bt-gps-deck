package app.btgpsdeck.deck.ui

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ActivityScenario
import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.GpsState
import app.btgpsdeck.core.SignalState
import app.btgpsdeck.deck.DeckState
import app.btgpsdeck.deck.Place
import app.btgpsdeck.deck.SetupItem
import app.btgpsdeck.deck.SinkResult
import app.btgpsdeck.deck.TabletState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

private val FIX = Fix(41.0082, 28.9784, 40.5, 20.0f, 90f, 4.2f, 0)
private val LIVE = DeckState(SignalState.LIVE, GpsState.FIXED, FIX, "Poco X7 Pro", SinkResult.OK)
private val COOL = TabletState(plugged = true, temperatureTenths = 314)
private val HOME = Place("Ev", 41.0, 29.0)
private val PLACES = listOf(HOME, Place("Annem (eski ev) & bahçe", 41.0, 29.0))

private class Scene(
    val name: String, val state: DeckState = LIVE, val tablet: TabletState = COOL, val places: List<Place> = PLACES,
    val missing: Set<SetupItem> = emptySet(),
)

private val SCENES = listOf(
    Scene("live"),
    Scene("fast", LIVE.copy(lastFix = FIX.copy(speedMps = 36.2f))),
    Scene("late", LIVE.copy(signal = SignalState.WARNING), COOL.copy(temperatureTenths = 462, hot = true)),
    Scene("lost", LIVE.copy(signal = SignalState.LOST, lastFix = null, phoneGps = GpsState.DISABLED)),
    Scene("parking", LIVE, TabletState(temperatureTenths = 314, parkSeconds = 24)),
    Scene("searching", DeckState(phoneName = "Poco X7 Pro", sink = SinkResult.OK), places = emptyList()),
    Scene("stopped", DeckState(), TabletState(), listOf(HOME)),
    Scene(
        "setup", DeckState(SignalState.WAITING, GpsState.FIXED, null, "Poco X7 Pro", SinkResult.NOT_ALLOWED),
        missing = setOf(SetupItem.LOCATION, SetupItem.MOCK_LOCATION_APP, SetupItem.BATTERY_EXEMPTION),
    ),
    Scene("many-places", places = PLACES + listOf("İş", "Okul", "Köy").map { HOME.copy(name = it) }),
)

/** The tablet has 1280x800 pixels. Its density was never read out, so the largest and the smallest likely ones count. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DeckScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var activity: ComponentActivity

    private var scene by mutableStateOf(SCENES.first())
    private var colors by mutableStateOf(DAY)
    private var fontScale by mutableStateOf(1f)

    @After
    fun tearDown() = activity.finish()

    private fun show() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        ActivityScenario.launch(ComponentActivity::class.java).onActivity {
            activity = it
            it.setContent { Scene() }
        }
    }

    @Composable
    private fun Scene() {
        val density = LocalDensity.current.density
        CompositionLocalProvider(LocalDeckColors provides colors, LocalDensity provides Density(density, fontScale)) {
            Box(Modifier.fillMaxSize().background(colors.ground)) {
                DeckScreen(scene.state, scene.tablet, scene.places, scene.missing, DeckActions({}, {}, {}, {}, {}, {}))
            }
        }
    }

    @Test
    @Config(qualifiers = "w853dp-h461dp-land-hdpi")
    fun `nothing is cut off or overlaps with large elements`() = check("hdpi")

    @Test
    @Config(qualifiers = "w1280dp-h728dp-land-mdpi")
    fun `nothing is cut off or overlaps with small elements`() = check("mdpi")

    private fun check(density: String) {
        show()
        for (look in listOf(DAY, NIGHT)) for (font in listOf(1f, 1.3f)) for (next in SCENES) {
            compose.runOnUiThread {
                scene = next
                colors = look
                fontScale = font
            }
            compose.waitForIdle()
            val name = "${next.name}-${if (look.dark) "night" else "day"}-$font-$density"
            savePicture(name)
            checkLayout(name, mayScroll = next.name == "many-places")
        }
    }

    private fun checkLayout(name: String, mayScroll: Boolean) {
        val all = SemanticsMatcher("any") { true }
        val nodes = compose.onAllNodes(all, useUnmergedTree = true).fetchSemanticsNodes()
        val texts = nodes.filter { SemanticsActions.GetTextLayoutResult in it.config }
        for (node in texts) {
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
            val text = results.single()
            val inside = text.size.height + 1 >= text.multiParagraph.height && !text.multiParagraph.didExceedMaxLines
            assertTrue("$name: \"${text.layoutInput.text}\" is cut off", inside)
        }
        if (mayScroll) return
        val screen = activity.window.decorView
        for (node in nodes) {
            // Zero scroll range: everything fits without it.
            val range = node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
            assertEquals("$name has to be scrolled", 0f, range?.maxValue?.invoke() ?: 0f)
        }
        val buttons = nodes.filter { SemanticsActions.OnClick in it.config }
        for (box in buttons.map(SemanticsNode::boundsInRoot)) {
            assertTrue("$name: $box is outside", box.right <= screen.width && box.bottom <= screen.height)
        }
        for (some in listOf(buttons, texts)) for (a in some) for (b in some) {
            if (a.id < b.id) assertFalse("$name: overlap", a.boundsInRoot.deflate(1f).overlaps(b.boundsInRoot))
        }
    }

    /** For a look at them: `deck/build/screenshots`. */
    private fun savePicture(name: String) = compose.runOnUiThread {
        val view = activity.window.decorView
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(picture))
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `phone without GPS or without its permission is named, instead of a frozen speed`() {
        show()
        // The position before it is still fresh for a few seconds.
        compose.runOnUiThread { scene = Scene("off", LIVE.copy(phoneGps = GpsState.DISABLED)) }
        compose.onNodeWithText("Telefonda konum kapalı", substring = true).assertExists()
        compose.onNodeWithText("72").assertDoesNotExist()
        compose.runOnUiThread { scene = Scene("no permission", LIVE.copy(phoneGps = GpsState.NO_PERMISSION)) }
        compose.onNodeWithText("konum izni yok", substring = true).assertExists()
    }

    @Test
    fun `speed is shown in kilometers per hour, as unknown, or not at all`() {
        show()
        compose.onNodeWithText("72").assertExists()
        compose.runOnUiThread { scene = Scene("no speed", LIVE.copy(lastFix = FIX.copy(speedMps = null))) }
        compose.onNodeWithText("--").assertExists()
        compose.runOnUiThread { scene = Scene("lost", LIVE.copy(signal = SignalState.LOST, lastFix = null)) }
        compose.onNodeWithText("--").assertDoesNotExist()
        compose.onNodeWithText("km/sa").assertDoesNotExist()
    }
}
