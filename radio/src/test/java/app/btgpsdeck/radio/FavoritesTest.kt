package app.btgpsdeck.radio

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class FavoritesTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private fun again() = Favorites(app).stations.value

    @Test
    fun `plays without a search, and stays empty once all were removed`() {
        assertTrue("a few, each with its use of data", STARTERS.size in 3..10 && STARTERS.all { it.megabytesPerHour != null })
        assertEquals(STARTERS.size, STARTERS.distinctBy { it.id }.size)
        assertEquals(STARTERS, again())
        Favorites(app).apply { stations.value.forEach(::remove) }
        assertEquals(emptyList<Station>(), again())
    }

    @Test
    fun `order and addresses survive`() {
        val favorites = Favorites(app)
        STARTERS.forEach(favorites::remove)
        val (a, b, c) = listOf(station("a"), station("b").copy(hls = true), station("c").copy(bitrate = 0))
        listOf(a, b, c, a).forEach(favorites::add)
        favorites.move(c, -1)
        favorites.move(a, -1)
        assertEquals(listOf(a, c, b), again())
        favorites.move(a, 5)
        assertEquals(listOf(c, b, a), again())
        repeat(MOST_FAVORITES - 3) { assertTrue(favorites.add(station("x$it"))) }
        assertFalse(favorites.add(station("one too many")))
        assertTrue("it is there already", favorites.add(b))
    }

    @Test
    fun `use of data is per hour, and unknown is not nothing`() {
        assertEquals(57, station("a").megabytesPerHour)
        assertNull(station("a").copy(bitrate = 0).megabytesPerHour)
    }
}
