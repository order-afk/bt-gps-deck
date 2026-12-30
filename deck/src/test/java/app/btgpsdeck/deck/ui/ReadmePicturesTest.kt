package app.btgpsdeck.deck.ui

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.GpsState
import app.btgpsdeck.core.Light
import app.btgpsdeck.core.SignalState
import app.btgpsdeck.core.Sun
import app.btgpsdeck.core.cover.CoverSeed
import app.btgpsdeck.deck.DeckState
import app.btgpsdeck.deck.Place
import app.btgpsdeck.deck.SinkResult
import app.btgpsdeck.deck.TabletState
import app.btgpsdeck.deck.music.Music
import app.btgpsdeck.deck.music.Progress
import app.btgpsdeck.deck.music.Radio
import app.btgpsdeck.deck.music.Reach
import app.btgpsdeck.deck.music.Song
import app.btgpsdeck.deck.music.Station
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Draws the pictures of the README from the real screens, into `deck/build/readme`. `scripts/readme-pictures.sh` runs this and
 * takes them over. Every place, song, artist, station and cover in here is invented, and has to stay so.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], qualifiers = "w1280dp-h800dp-land-mdpi")
class ReadmePicturesTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var screen by mutableStateOf<@Composable () -> Unit>({})

    @Test
    fun `pictures in English`() = draw(
        "en",
        Words(
            places = listOf("Home", "Office", "Beach house"), song = "Paper Lanterns", artist = "The Quiet Harbour",
            stations = listOf("Radio Lighthouse", "Meadow FM", "Night Train", "Radio Pinecone", "Coast 101", "Old Tape"),
        ),
    )

    @Test
    fun `pictures in Turkish`() = draw(
        "tr",
        Words(
            places = listOf("Ev", "İş", "Yazlık"), song = "Kâğıt Fenerler", artist = "Sessiz Liman",
            stations = listOf("Radyo Fener", "Çayır FM", "Gece Treni", "Radyo Kozalak", "Sahil 101", "Eski Kaset"),
        ),
    )

    private class Words(val places: List<String>, val song: String, val artist: String, val stations: List<String>)

    private fun draw(language: String, words: Words) {
        RuntimeEnvironment.setQualifiers("+$language")
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        val day = Now("14.20", Sun(50.0, -20.0))
        val night = Now("21.05", Sun(-40.0, 170.0))
        val nothing = DeckActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        val places = words.places.mapIndexed { index, name -> Place(name, 0.0, 0.0, index) }
        val music = Music(
            playing = true, hasAccess = true, canSeek = true,
            song = Song(words.song, words.artist, COVER, CoverSeed.ofColor(COVER_GROUND), durationMs = 214_000),
            progress = Progress(83_000, 0f, 0),
        )
        val radio = Radio(
            words.stations.first(), Reach.STATIONS, playing = true, title = words.stations.first(), isOwn = true,
            stations = words.stations.map { Station(it, it) }, station = words.stations.first(),
        )
        val live = outlook(live(speedMps = 20f), silent = false)
        val cool = TabletState(plugged = true, temperatureTenths = 314)

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var activity: ComponentActivity
            scenario.onActivity {
                activity = it
                it.setContent { screen() }
            }
            fun save(name: String, content: @Composable () -> Unit) {
                compose.runOnUiThread { screen = content }
                compose.waitForIdle()
                compose.runOnUiThread { save(activity, "$name-$language") }
            }
            save("home-day") { DeckScreen(live, cool, day, places, music, 0, nothing) }
            save("home-night") { DeckScreen(outlook(live(speedMps = 13.4f), silent = false), cool, night, places, music, 0, nothing) }
            save("music") { MusicScreen(music, Bars(0.6f, 0.8f, {}, {}), live, Light.DAY, nothing) }
            save("radio") { RadioScreen(radio, live, Light.DAY, nothing) }
            save("everything") { EverythingScreen(live, Light.DAY, places, emptySet(), hasRadio = false, nothing) }
        }
    }

    private fun live(speedMps: Float) =
        DeckState(SignalState.LIVE, GpsState.FIXED, Fix(0.0, 0.0, 0.0, speedMps, 90f, 4f, 0), "Phone", SinkResult.OK)

    private fun save(activity: ComponentActivity, name: String) {
        val view = activity.window.decorView
        assertEquals("1280x800", "${view.width}x${view.height}")
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(picture))
        val file = File("build/readme/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

private const val COVER_GROUND = 0xFF1F5C8A.toInt()

/** Made up for these pictures: three paper lanterns over the water. */
private val COVER: ImageBitmap = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply {
    eraseColor(COVER_GROUND)
    val canvas = Canvas(this)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun lantern(x: Float, y: Float, size: Float) {
        paint.color = 0xFFF29A4A.toInt()
        canvas.drawRoundRect(x - size * 0.4f, y - size * 0.5f, x + size * 0.4f, y + size * 0.5f, size * 0.2f, size * 0.2f, paint)
        paint.color = 0xFFFFE3A6.toInt()
        canvas.drawCircle(x, y + size * 0.12f, size * 0.22f, paint)
    }
    lantern(120f, 130f, 110f)
    lantern(265f, 90f, 80f)
    lantern(340f, 215f, 60f)
    paint.color = 0xFF123A5C.toInt()
    canvas.drawRect(0f, 290f, 400f, 400f, paint)
    paint.color = 0xFFF29A4A.toInt()
    for ((x, half) in listOf(120f to 44f, 265f to 32f, 340f to 24f)) canvas.drawRect(x - half, 318f, x + half, 326f, paint)
}.asImageBitmap()
