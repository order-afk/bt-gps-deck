package app.btgpsdeck.deck.places

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import app.btgpsdeck.deck.Place
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class OrganicMapsTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val maps = OrganicMaps(app)
    private val home = Place("Ev", 41.0082, 28.9784)
    private val systemLocale = Locale.getDefault()

    @Before
    fun setUp() = Locale.setDefault(Locale.forLanguageTag("tr-TR"))

    @After
    fun tearDown() = Locale.setDefault(systemLocale)

    @Test
    fun `nothing starts when it is not installed`() {
        install("com.example.othermap")
        assertFalse(maps.isInstalled())
        assertFalse(maps.openMap())
        assertFalse(maps.openPlace(home))
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test
    fun `app from F-Droid and app from organicmaps_app are both found`() {
        for (name in listOf("app.organicmaps", "app.organicmaps.web")) {
            install(name)
            assertTrue(maps.isInstalled())
            assertTrue(maps.openMap())
            assertEquals(name, shadowOf(app).nextStartedActivity.component?.packageName)
            assertTrue(maps.openPlace(home))
            assertEquals(name, shadowOf(app).nextStartedActivity.`package`)
            shadowOf(app.packageManager).deletePackage(name)
        }
    }

    @Test
    fun `map comes to the front as from the home screen, so a running route goes on`() {
        install("app.organicmaps")
        maps.openMap()
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertTrue(intent.hasCategory(Intent.CATEGORY_LAUNCHER))
        // Android compares this too, and with a package it would start a second copy on top of the route.
        assertNull(intent.`package`)
        assertNotEquals(0, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun `place goes to Organic Maps only, as a point with a name`() {
        install("app.organicmaps")
        install("com.example.othermap")
        maps.openPlace(home)
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("geo:41.0082,28.9784?q=41.0082,28.9784(Ev)", intent.dataString)
        assertNotEquals(0, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun `name survives in the link`() {
        for (name in listOf("Annem (eski ev)", "Çiğ Köfte & Şalgam", "50% + 1", "a?b#c=d/e", ")(", "İş ığüöÇ")) {
            val link = geoLink(Place(name, 41.0082, 28.9784))
            assertEquals(link, name, nameAsOrganicMapsReadsIt(link))
            assertTrue(link, link.all { it.code in 33..126 })
        }
    }

    /**
     * Follows `GeoParser::Parse` in Organic Maps' `libs/ge0/geo_url_parser.cpp`: the name is what stands between the
     * last `(` and a `)` at the very end. The rest has to be a clean link, or the whole place is refused.
     */
    private fun nameAsOrganicMapsReadsIt(link: String): String {
        assertEquals(')', link.last())
        val start = link.lastIndexOf('(')
        assertEquals("geo:41.0082,28.9784?q=41.0082,28.9784", link.substring(0, start))
        return Uri.decode(link.substring(start + 1, link.length - 1).replace("+", "%20"))
    }

    private fun install(name: String) {
        val activity = ComponentName(name, "$name.Main")
        val packages = shadowOf(app.packageManager)
        packages.addActivityIfNotPresent(activity)
        packages.addIntentFilterForActivity(
            activity,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
    }
}
