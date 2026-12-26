package app.btgpsdeck.deck.places

import app.btgpsdeck.deck.Place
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
    private val odd = Place("Annem & \"(eski)\" ığüşöç", -33.856784, 151.215297)

    private fun open() = SavedPlaces(RuntimeEnvironment.getApplication())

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
