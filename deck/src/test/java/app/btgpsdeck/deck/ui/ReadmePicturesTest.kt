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
import org.junit.Assume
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
 * Draws the pictures of the README from the real screens into the directory named by `BT_GPS_DECK_IMAGES`.
 * Skipped during normal unit tests and `qa-gate.sh`; `scripts/readme-pictures.sh` sets the variable and runs it.
 * All locations and speeds come from the synthetic `src/debug/assets/drive.csv` route; every place, song, artist,
 * station and cover is invented and must stay so.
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
        val outDir = System.getenv("BT_GPS_DECK_IMAGES")?.takeIf { it.isNotBlank() }?.let(::File)
        Assume.assumeTrue("Set BT_GPS_DECK_IMAGES to generate README screenshots", outDir != null)
        outDir!!.mkdirs()

        val fixes = loadDriveFixes(File("src/debug/assets/drive.csv"))
        val dayFix = requireNotNull(fixes[86000L]) { "Missing 86000 ms row in drive.csv" }
        val nightFix = requireNotNull(fixes[13000L]) { "Missing 13000 ms row in drive.csv" }
        val placeCoords = listOf(3000L, 61000L, 88000L).map { ms ->
            requireNotNull(fixes[ms]) { "Missing $ms ms row in drive.csv" }
        }

        RuntimeEnvironment.setQualifiers("+$language")
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        val day = Now("14.20", Sun(50.0, -20.0))
        val night = Now("21.05", Sun(-40.0, 170.0))
        val nothing = DeckActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        val places = words.places.mapIndexed { index, name ->
            Place(name, placeCoords[index].latitude, placeCoords[index].longitude, index)
        }
        val music = Music(
            playing = true, hasAccess = true, canSeek = true,
            song = Song(words.song, words.artist, COVER, CoverSeed.ofColor(COVER_GROUND), durationMs = 214_000),
            progress = Progress(83_000, 0f, 0),
        )
        val radio = Radio(
            words.stations.first(), Reach.STATIONS, playing = true, title = words.stations.first(), isOwn = true,
            stations = words.stations.map { Station(it, it) }, station = words.stations.first(),
        )
        val dayLive = outlook(live(dayFix), silent = false)
        val nightLive = outlook(live(nightFix), silent = false)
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
                compose.runOnUiThread { save(activity, outDir, "$name-$language") }
            }
            save("home-day") { DeckScreen(dayLive, cool, day, places, music, 0, nothing) }
            save("home-night") { DeckScreen(nightLive, cool, night, places, music, 0, nothing) }
            save("music-day") { MusicScreen(music, Bars(0.6f, 0.8f, {}, {}), dayLive, Light.DAY, nothing) }
            save("music-night") { MusicScreen(music, Bars(0.6f, 0.8f, {}, {}), nightLive, Light.NIGHT, nothing) }
            save("radio-day") { RadioScreen(radio, dayLive, Light.DAY, nothing) }
            save("radio-night") { RadioScreen(radio, nightLive, Light.NIGHT, nothing) }
            save("everything-day") { EverythingScreen(dayLive, Light.DAY, places.take(2), emptySet(), hasRadio = true, nothing) }
            save("everything-night") { EverythingScreen(nightLive, Light.NIGHT, places.take(2), emptySet(), hasRadio = true, nothing) }
        }
    }

    private fun loadDriveFixes(csv: File): Map<Long, Fix> {
        require(csv.isFile) { "Synthetic drive file not found: ${csv.path}" }
        return buildMap {
            for (raw in csv.readLines()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val fields = line.split(',').map(String::trim)
                if (fields.size != 7) continue
                put(
                    fields[0].toLong(),
                    Fix(
                        latitude = fields[1].toDouble(),
                        longitude = fields[2].toDouble(),
                        altitudeM = fields[3].toDoubleOrNull(),
                        speedMps = fields[4].toFloatOrNull(),
                        bearingDeg = fields[5].toFloatOrNull(),
                        accuracyM = fields[6].toFloat(),
                        ageMs = 0,
                    ),
                )
            }
        }
    }

    private fun live(fix: Fix) = DeckState(SignalState.LIVE, GpsState.FIXED, fix, "Phone", SinkResult.OK)

    private fun save(activity: ComponentActivity, outDir: File, name: String) {
        val view = activity.window.decorView
        assertEquals("1280x800", "${view.width}x${view.height}")
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(picture))
        File(outDir, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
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
