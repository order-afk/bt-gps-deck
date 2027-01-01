package app.btgpsdeck.deck.places

import app.btgpsdeck.deck.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import android.os.Looper

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SavedPlacesTest {
    private val home = Place("Ev", 41.0082, 28.9784)
    private val odd = Place("Annem & \"(eski)\" ığüşöç", -33.856784, 151.215297, color = 1)

    private fun open() = SavedPlaces(RuntimeEnvironment.getApplication(), Dispatchers.Unconfined)

    @Test
    fun `places are still there after a restart, in the order they were saved`() = runTest {
        assertEquals(emptyList<Place>(), open().places.first())
        open().save(home)
        open().save(odd)
        assertEquals(listOf(home, odd), open().places.first())
    }

    @Test
    fun `same name replaces the place and keeps its position in the list`() = runTest {
        open().save(home)
        open().save(odd)
        val moved = home.copy(latitude = 39.925533, longitude = 32.866287)
        open().save(moved)
        assertEquals(listOf(moved, odd), open().places.first())
    }

    @Test
    fun `only the named place is removed`() = runTest {
        open().save(home)
        open().save(odd)
        open().remove("Ev")
        open().remove("not there")
        assertEquals(listOf(odd), open().places.first())
    }

    private suspend fun colors() = open().places.first().associate { it.name to it.color }

    @Test
    fun `each place gets a color of its own as long as there are enough`() = runTest {
        for (name in listOf("a", "b", "c", "d", "e", "f", "g")) open().save(home.copy(name = name))
        assertEquals(mapOf("a" to 0, "b" to 1, "c" to 2, "d" to 3, "e" to 4, "f" to 5, "g" to 0), colors())
        open().remove("c")
        open().save(home.copy(name = "new"))
        assertEquals("the free one", 2, colors()["new"])
        open().save(home.copy(name = "b", latitude = 40.0))
        assertEquals("the same place", 1, colors()["b"])
    }

    @Test
    fun `places from before the colors get theirs in order and keep them`() = runTest {
        val old = """[{"name":"a","latitude":1.5,"longitude":2.5},{"name":"b","latitude":1.5,"longitude":2.5}]"""
        RuntimeEnvironment.getApplication().getSharedPreferences("places", 0).edit().putString("places", old).commit()
        assertEquals(mapOf("a" to 0, "b" to 1), colors())
        open().remove("a")
        assertEquals(mapOf("b" to 1), colors())
    }

    @Test
    fun `whoever is watching sees each change`() = runTest(UnconfinedTestDispatcher()) {
        val seen = mutableListOf<List<Place>>()
        val watching = backgroundScope.launch { open().places.collect { seen += it } }
        open().save(home)
        shadowOf(Looper.getMainLooper()).idle()
        open().remove("Ev")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(emptyList(), listOf(home), emptyList()), seen)
        watching.cancel()
    }
}
