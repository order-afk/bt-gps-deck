package app.btgpsdeck.deck.ui

import android.app.Application
import android.content.Intent
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.activity.compose.setContent
import app.btgpsdeck.core.Fix
import app.btgpsdeck.core.Light
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
class NowTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val realZone = TimeZone.getDefault()
    private var here by mutableStateOf<Fix?>(null)
    private lateinit var now: Now

    @After
    fun tearDown() = TimeZone.setDefault(realZone)

    private fun show() {
        Robolectric.setupActivity(ComponentActivity::class.java).setContent { now = rememberNow(here) }
        compose.waitForIdle()
    }

    @Test
    fun `clock changes at once when the time of the tablet does`() {
        TimeZone.setDefault(TimeZone.getTimeZone("GMT+3"))
        show()
        val before = now.clock
        TimeZone.setDefault(TimeZone.getTimeZone("GMT+5"))
        app.sendBroadcast(Intent(Intent.ACTION_TIMEZONE_CHANGED))
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
        assertEquals((before.take(2).toInt() + 2) % 24, now.clock.take(2).toInt())
    }

    @Test
    fun `sun is the one where the car is, and after that the one of the last drive`() {
        show()
        assertEquals("before the first drive, with a light tablet", Light.DAY, now.sun.light)
        val unknown = now.sun
        here = Fix(41.0082, 28.9784, null, null, null, 4.2f, 0)
        compose.waitForIdle()
        val istanbul = now.sun
        assertNotEquals(unknown, istanbul)
        here = Fix(-33.86, 151.21, null, null, null, 4.2f, 0)
        compose.waitForIdle()
        val sydney = now.sun
        assertNotEquals(istanbul, sydney)
        here = null
        compose.waitForIdle()
        assertEquals("the signal is lost", sydney, now.sun)
    }
}
