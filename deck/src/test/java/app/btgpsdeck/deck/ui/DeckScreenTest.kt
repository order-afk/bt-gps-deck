package app.btgpsdeck.deck.ui

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import app.btgpsdeck.deck.R
import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.GpsState
import app.btgpsdeck.core.Light
import app.btgpsdeck.core.OwnRadio.Trouble
import app.btgpsdeck.core.SignalState
import app.btgpsdeck.core.Sun
import app.btgpsdeck.core.cover.CoverSeed
import app.btgpsdeck.deck.DeckState
import app.btgpsdeck.deck.Place
import app.btgpsdeck.deck.SetupItem
import app.btgpsdeck.deck.SinkResult
import app.btgpsdeck.deck.TabletState
import app.btgpsdeck.deck.apps.AppsScreen
import app.btgpsdeck.deck.apps.InstalledApp
import app.btgpsdeck.deck.music.Music
import app.btgpsdeck.deck.music.Progress
import app.btgpsdeck.deck.music.Radio
import app.btgpsdeck.deck.music.Reach
import app.btgpsdeck.deck.music.Song
import app.btgpsdeck.deck.music.Station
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
private val LOST = LIVE.copy(signal = SignalState.LOST, lastFix = null)
private val SEARCHING = DeckState(phoneName = "Poco X7 Pro", sink = SinkResult.OK)
private val COOL = TabletState(plugged = true, temperatureTenths = 314)
private val HOT = COOL.copy(temperatureTenths = 462, hot = true)
private val HOME = Place("Ev", 41.0, 29.0, 0)
private val PLACES = listOf(HOME, Place("Annem (eski ev) & bahçe", 41.0, 29.0, 1))
private val MANY = PLACES + listOf("İş", "Okul", "Köy").mapIndexed { index, name -> Place(name, 41.0, 29.0, index + 2) }
private val SOME_MISSING = setOf(SetupItem.LOCATION, SetupItem.MOCK_LOCATION_APP, SetupItem.BATTERY_EXEMPTION)

private val SUNS = mapOf(Light.DAY to Sun(50.0, -20.0), Light.LOW to Sun(1.0, 85.0), Light.NIGHT to Sun(-40.0, 170.0))

/** [mayCut] is the user's text that is too long for its place on purpose. */
private class Scene(
    val name: String, val mayScroll: Boolean = false, val mayCut: String? = null, val screen: @Composable (Now) -> Unit,
)

private val NOTHING = DeckActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})

private fun deck(
    name: String, state: DeckState = LIVE, tablet: TabletState = COOL, places: List<Place> = PLACES, missing: Int = 0,
    silent: Boolean = false, music: Music = SONG, radio: Radio? = null,
) = Scene(name, mayCut = (if (radio != null) radio.title ?: radio.name else music.song?.title)?.takeIf { it.length > 12 }) {
    DeckScreen(outlook(state, silent), tablet, it, places, music, missing, NOTHING, radio)
}

private val STATIONS = listOf(
    "Kral FM", "TRT Nağme", "Radyo Eksen", "Power Türk", "NTV Radyo", "Süper FM", "Best FM", "Metro FM",
    "İstanbul Üniversitesi Radyosu 93.6", "Açık Radyo", "Joy", "Alem FM", "Slow Türk",
).map { Station(it, it) }
private val KEYS_ONLY = Radio("FM Radyo", Reach.KEYS)
private val OWN = tuned(5).copy(name = "BT GPS Radyo", isOwn = true, trouble = Trouble.NO_NETWORK)
private val OPEN_ONLY = Radio("FM Radyo", Reach.OPEN)
private fun tuned(count: Int) =
    Radio("Transistor", Reach.STATIONS, playing = true, title = "TRT Nağme", stations = STATIONS.take(count), station = "TRT Nağme")

private fun radio(name: String, radio: Radio, state: DeckState = LIVE, mayScroll: Boolean = false, mayCut: String? = null) =
    Scene("radio-$name", mayScroll, mayCut) { RadioScreen(radio, outlook(state, false), it.sun.light, NOTHING) }

private val SONG = Music(
    playing = true, hasAccess = true, player = "Müzik çalar",
    song = Song("Şarkı adı", "Sanatçı", cover = null, seed = null, durationMs = 210_000),
    progress = Progress(72_000, 0f, 0), canSeek = true,
)
private const val LONG = "Bir şarkının çok uzun, neredeyse bitmeyen ve ekrana zor sığan adı (canlı kayıt, 2004)"

private fun named(title: String, artist: String? = "Sanatçı", cover: ImageBitmap? = null, seed: CoverSeed? = null) =
    SONG.copy(song = SONG.song!!.copy(title = title, artist = artist, cover = cover, seed = seed))

private fun picture(width: Int, height: Int, color: Long) = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
    eraseColor(color.toInt())
    Canvas(this).drawCircle(width / 2f, height / 2f, height / 3f, Paint().apply { this.color = 0xFFF2C230.toInt() })
}.asImageBitmap()

private fun music(name: String, music: Music, state: DeckState = LIVE, brightness: Float? = 0.8f, mayCut: String? = null) =
    Scene(name, mayCut = mayCut) { MusicScreen(music, Bars(0.6f, brightness, {}, {}), outlook(state, false), it.sun.light, NOTHING) }

private fun everything(
    name: String, state: DeckState, places: List<Place>, missing: Set<SetupItem>, mayScroll: Boolean = false, hasRadio: Boolean = false,
) = Scene(name, mayScroll) { EverythingScreen(outlook(state, false), it.sun.light, places, missing, hasRadio, NOTHING) }

private val APPS = listOf("Ayarlar", "Dosyalar", "Müzik", "Organic Maps", "Ses Kaydedici ve Not Defteri", "Takvim", "Telefon Yöneticisi")
    .plus((1..12).map { "Uygulama $it" }).mapIndexed { index, name ->
        val icon = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF000000.toInt() or index * 0x1F3A57) }
        InstalledApp(name, ComponentName("app$index", "Main"), icon.asImageBitmap())
    }

/** On a ground about as bright as the map, with the buttons of Organic Maps that are next to them on the T8. */
private fun overMap(name: String, hasPosition: Boolean, knob: Knob) = Scene(name) {
    val light = it.sun.light
    DrivingScreen(if (light == Light.NIGHT) Color(0xFF1F2A30) else Color(0xFFE4E9E3)) {
        for ((x, y) in listOf(12 to 12, 12 to 156, 12 to 236)) {
            Box(Modifier.align(Alignment.BottomEnd).offset((-x).dp, (-y).dp).size(72.dp).background(Color.White, CircleShape))
        }
        Box(Modifier.align(Alignment.BottomEnd).offset((-105).dp, (-24).dp)) { MapButtons(light, hasPosition, knob, {}, {}) }
    }
}

private val SCENES = listOf(
    deck("live"),
    deck("fast", LIVE.copy(lastFix = FIX.copy(speedMps = 36.2f)), places = listOf(HOME, HOME.copy(name = "Okul", color = 1))),
    deck("late", LIVE.copy(signal = SignalState.WARNING), HOT),
    deck("lost", LOST, HOT, MANY),
    deck("searching", SEARCHING, places = emptyList()),
    deck("waiting", SEARCHING.copy(signal = SignalState.WAITING)),
    deck("stopped", DeckState(), TabletState(), listOf(HOME)),
    deck("not-set-up", LIVE.copy(sink = SinkResult.NOT_ALLOWED), HOT, listOf(HOME.copy(name = "Üniversitedeki İngilizce kütüphanesi")), 3),
    deck("bluetooth-off", SEARCHING.copy(bluetoothOff = true), HOT, listOf(HOME.copy(name = "İş"), HOME.copy(name = "🏠"))),
    deck("location-off", LOST.copy(sink = SinkResult.LOCATION_OFF), HOT),
    deck("phone-location-off", LOST.copy(phoneGps = GpsState.DISABLED), HOT),
    deck("phone-not-allowed", LOST.copy(phoneGps = GpsState.NO_PERMISSION), HOT),
    deck("phone-silent", SEARCHING, HOT, silent = true),
    Scene("parking") { ParkingScreen(24, it.sun.light) {} },
    deck("nothing-plays", music = Music()),
    deck("long-song", music = named(LONG).copy(starting = true, playing = false)),
    radio("own-no-network", OWN),
    radio("own-station-silent", OWN.copy(trouble = Trouble.STATION), LOST),
    radio("own-refused", OWN.copy(trouble = null, refused = STATIONS[1])),
    deck("own-radio-no-network", radio = OWN),
    deck("own-radio-station-silent", radio = OWN.copy(trouble = Trouble.STATION)),
    music("music", SONG),
    music("music-cover", named("Kırmızı", cover = picture(400, 400, 0xFF9A1428), seed = CoverSeed.ofColor(0xFF9A1428.toInt()))),
    music("music-white-cover", named("Beyaz", cover = picture(640, 360, 0xFFFFFFFF), seed = CoverSeed.GREY)),
    music("music-yellow", named("Sarı", cover = picture(300, 420, 0xFFE8C81E), seed = CoverSeed.ofColor(0xFFE8C81E.toInt()))),
    music("music-long", named(LONG, artist = LONG), brightness = null, mayCut = LONG),
    music("music-long-word", named("Karşıyakalılardan"), LIVE.copy(signal = SignalState.WARNING)),
    music("music-unknown", Music(), LOST),
    music("music-starting", Music(starting = true, hasAccess = true, player = "Müzik çalar"), SEARCHING, brightness = null),
    everything("everything", LIVE, PLACES, emptySet()),
    everything("everything-late", LIVE.copy(signal = SignalState.WARNING), MANY.take(3), SOME_MISSING),
    everything("everything-lost", LOST.copy(sink = SinkResult.NOT_ALLOWED), emptyList(), setOf(SetupItem.MOCK_LOCATION_APP)),
    everything("everything-many", SEARCHING, MANY, emptySet(), mayScroll = true),
    everything("everything-radio", LIVE, PLACES, emptySet(), hasRadio = true),
    everything("everything-radio-many", LIVE, MANY.take(3), emptySet(), mayScroll = true, hasRadio = true),
    deck("radio-on", radio = tuned(2)),
    deck("radio-unknown", radio = KEYS_ONLY),
    deck("radio-open", LOST, radio = OPEN_ONLY),
    radio("stations", tuned(13), mayScroll = true),
    radio("few-stations", tuned(5).copy(refused = STATIONS[8], station = null, playing = false)),
    radio("eight-stations", tuned(8).copy(refused = STATIONS[0], hasAccess = true), LOST),
    radio("keys", KEYS_ONLY),
    radio("keys-known", KEYS_ONLY.copy(playing = true, title = LONG), LIVE.copy(signal = SignalState.WARNING), mayCut = LONG),
    radio("asking", KEYS_ONLY.copy(asking = true)),
    radio("open", OPEN_ONLY, SEARCHING),
    overMap("over-map", hasPosition = true, Knob.PAUSE),
    overMap("over-map-lost", hasPosition = false, Knob.PLAY),
    overMap("over-map-radio", hasPosition = true, Knob.EITHER),
    overMap("over-map-radio-open", hasPosition = true, Knob.OPEN),
    Scene("apps", mayScroll = true) { AppsScreen(APPS, outlook(LIVE, false), it.sun.light, {}, {}) },
)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DeckScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var activity: ComponentActivity

    private var scene by mutableStateOf(SCENES.first())
    private var now by mutableStateOf(Now("14.20", SUNS.getValue(Light.DAY)))

    @After
    fun tearDown() = activity.finish()

    private fun show() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        ActivityScenario.launch(ComponentActivity::class.java).onActivity {
            activity = it
            it.setContent { key(scene) { scene.screen(now) } }
        }
    }

    /** The T8, less one pixel in both directions. `10 inch` below has exactly its 1280x800. */
    @Test
    @Config(qualifiers = "w853dp-h533dp-land-hdpi", fontScale = 1.3f)
    fun `everything has its place on the whole screen, with a large font too`() = check("full")

    /** If EMUI keeps its bars on the screen, about this much is left. */
    @Test
    @Config(qualifiers = "w1280dp-h692dp-land-mdpi")
    fun `everything has its place next to Android's bars`() = check("bars")

    // Tablets of other sizes. The layout is the same on every Android, so one of them is enough here.

    @Test
    @Config(sdk = [29], qualifiers = "w1024dp-h600dp-land-mdpi")
    fun `everything has its place on 7 inch`() = check("7-inch")

    @Test
    @Config(sdk = [29], qualifiers = "w1024dp-h768dp-land-mdpi")
    fun `everything has its place on 4 to 3`() = check("4-to-3")

    @Test
    @Config(sdk = [29], qualifiers = "w1280dp-h800dp-land-mdpi")
    fun `everything has its place on 10 inch`() = check("10-inch")

    /** The smallest one. Its 56 dp are nearly the 120 of 800. */
    @Test
    @Config(sdk = [29], qualifiers = "w731dp-h411dp-land-hdpi")
    fun `everything has its place on a small screen`() = check("small")

    /** Every scene in both languages of the app, as the words are not equally long. */
    private fun check(size: String) {
        for (language in listOf("en", "tr")) {
            RuntimeEnvironment.setQualifiers("+$language")
            show()
            checkScenes("$language-$size")
            activity.finish()
        }
    }

    private fun checkScenes(size: String) {
        for ((light, sun) in SUNS) for (next in SCENES) {
            compose.runOnUiThread {
                scene = next
                now = Now(if (light == Light.NIGHT) "21.05" else "14.20", sun)
            }
            compose.waitForIdle()
            val name = "${next.name}-${light.name.lowercase()}-$size"
            savePicture(name)
            checkLayout(name, next.mayScroll, next.mayCut)
            if (next.name.startsWith("music")) checkMusicFillsTheScreen(name)
        }
    }

    /** What is above the buttons ends as far from them as it begins from the top. */
    private fun checkMusicFillsTheScreen(name: String) {
        val volume = compose.onNodeWithContentDescription(activity.getString(R.string.volume)).fetchSemanticsNode().boundsInRoot
        val buttons = compose.onNodeWithText(activity.getString(R.string.previous_song)).fetchSemanticsNode().boundsInRoot
        val gap = buttons.top - volume.bottom
        assertTrue("$name: empty strip of ${gap - volume.top}", gap <= volume.top + 2)
    }

    private fun checkLayout(name: String, mayScroll: Boolean, mayCut: String?) {
        val all = SemanticsMatcher("any") { true }
        val nodes = compose.onAllNodes(all, useUnmergedTree = true).fetchSemanticsNodes()
        val screen = activity.window.decorView
        val unit = minOf(screen.width / 1280f, screen.height / 800f)
        val texts = nodes.filter { SemanticsActions.GetTextLayoutResult in it.config }
        val letters = mutableListOf<Rect>()
        for (node in texts) {
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
            val text = results.single()
            val size = with(text.layoutInput) { with(density) { style.fontSize.toPx() } }
            val box = node.boundsInRoot
            letters += box.copy(top = box.top + text.firstBaseline - size * 0.75f, bottom = box.top + text.lastBaseline + size * 0.25f)
            val isWhole = !text.multiParagraph.didExceedMaxLines || text.layoutInput.text.text == mayCut
            val inside = text.size.height + 1 >= text.multiParagraph.height && isWhole
            assertTrue("$name: \"${text.layoutInput.text}\" is cut off", inside)
            assertTrue("$name: \"${text.layoutInput.text}\" is small", text.layoutInput.style.fontSize.value >= 28)
            // A word that is broken in the middle. The names of places and apps are the user's, and may need it.
            val broken = (0 until text.lineCount - 1).any { text.layoutInput.text[text.getLineEnd(it) - 1].isLetter() }
            assertFalse("$name: \"${text.layoutInput.text}\" is broken", broken)
        }
        val dp = activity.resources.displayMetrics.density
        val buttons = nodes.filter { SemanticsActions.OnClick in it.config }
        for (node in buttons) {
            val least = minOf(node.size.width, node.size.height) + 1
            assertTrue("$name: button of $least", least >= 120 * unit && least >= 56 * dp)
        }
        if (mayScroll) return
        for (node in nodes) {
            // Zero scroll range: everything fits without it.
            val range = node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
            assertEquals("$name has to be scrolled", 0f, range?.maxValue?.invoke() ?: 0f)
        }
        for (box in (buttons + texts).map(SemanticsNode::boundsInRoot)) {
            assertTrue("$name: $box is outside", box.right <= screen.width + 1 && box.bottom <= screen.height + 1)
        }
        for (some in listOf(buttons.map(SemanticsNode::boundsInRoot), letters)) for (a in some) for (b in some) {
            assertFalse("$name: $a and $b overlap", a !== b && a.deflate(1f).overlaps(b))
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
    fun `speed is shown in kilometers per hour, as unknown, or not at all`() {
        show()
        compose.onNodeWithText("72").assertExists()
        compose.runOnUiThread { scene = deck("no speed", LIVE.copy(lastFix = FIX.copy(speedMps = null))) }
        compose.onNodeWithText("--").assertExists()
        for (page in listOf(deck("lost", LOST), everything("lost", LOST, PLACES, emptySet()))) {
            compose.runOnUiThread { scene = page }
            compose.onNodeWithText(activity.getString(R.string.signal_lost)).assertExists()
            compose.onNodeWithText("--").assertDoesNotExist()
            compose.onNodeWithText(activity.getString(R.string.speed_unit)).assertDoesNotExist()
        }
    }

    @Test
    @Config(qualifiers = "w853dp-h533dp-land-hdpi")
    fun `finger on the bar moves the song when it is lifted, and the bar waits for the player`() {
        val moves = mutableListOf<Long>()
        val actions = DeckActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { moves += it })
        var song by mutableStateOf(SONG.copy(playing = false))
        show()
        compose.runOnUiThread {
            scene = Scene("move") { MusicScreen(song, Bars(0.6f, 0.8f, {}, {}), outlook(LIVE, false), it.sun.light, actions) }
        }
        val bar = compose.onNodeWithContentDescription(activity.getString(R.string.song_position))
        fun shows(time: String) = compose.onNodeWithText("$time / 3.30").assertExists()
        shows("1.12")
        bar.performTouchInput { down(center) }
        shows("1.45")
        bar.performTouchInput { moveTo(centerRight.copy(x = right + 50)) }
        shows("3.30")
        assertTrue("the finger is still down", moves.isEmpty())
        bar.performTouchInput { moveTo(center); up() }
        assertEquals(105_000.0, moves.single().toDouble(), 500.0)
        shows("1.45")
        compose.runOnUiThread { song = song.copy(progress = Progress(107_000, 0f, 1)) }
        shows("1.47")

        bar.performTouchInput { down(centerLeft) }
        shows("0.00")
        compose.runOnUiThread { song = song.copy(song = song.song!!.copy(title = "Sonraki")) }
        bar.performTouchInput { up() }
        assertEquals("not in the next song", 1, moves.size)
        shows("1.47")

        bar.performTouchInput { click(centerLeft) }
        shows("0.00")
        compose.mainClock.advanceTimeBy(2500)
        shows("1.47") // The player did not do it.

        compose.runOnUiThread { song = song.copy(canSeek = false) }
        bar.assertDoesNotExist()
    }

    @Test
    fun `map gives way to connecting when the bridge has ended`() {
        show()
        compose.onNodeWithText(activity.getString(R.string.open_map)).assertExists()
        compose.runOnUiThread { scene = deck("stopped", DeckState()) }
        compose.onNodeWithText(activity.getString(R.string.connect)).assertExists()
        compose.onNodeWithText(activity.getString(R.string.open_map)).assertDoesNotExist()
    }
}
