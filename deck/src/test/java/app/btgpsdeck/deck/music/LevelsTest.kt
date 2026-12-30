package app.btgpsdeck.deck.music

import android.app.AppOpsManager
import android.app.Application
import android.media.AudioManager
import android.os.Process
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class LevelsTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val audio = app.getSystemService(AudioManager::class.java)

    private fun allowed(mode: Int) = shadowOf(app.getSystemService(AppOpsManager::class.java))
        .setMode(AppOpsManager.OPSTR_WRITE_SETTINGS, Process.myUid(), app.packageName, mode)

    @Test
    fun `volume goes from the first step to the last, and never to silence`() {
        val levels = Levels(app)
        levels.changeVolume(1f)
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        assertEquals(1f, levels.volume, 0f)
        levels.changeVolume(-0.2f)
        assertEquals("the directions are still heard", 1, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        assertEquals(0f, levels.volume, 0f)
    }

    @Test
    fun `brightness needs the permission, stays readable, and replaces the automatic one`() {
        allowed(AppOpsManager.MODE_ERRORED)
        val levels = Levels(app)
        levels.changeBrightness(1f)
        assertNull(levels.brightness)
        assertNull("nothing was written", Settings.System.getString(app.contentResolver, Settings.System.SCREEN_BRIGHTNESS))

        allowed(AppOpsManager.MODE_ALLOWED)
        Settings.System.putInt(app.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 1)
        for (level in listOf(0f, 0.3f, 1f)) {
            levels.changeBrightness(level)
            assertEquals(level, levels.brightness!!, 0.02f)
        }
        assertEquals(0, Settings.System.getInt(app.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE))
        levels.changeBrightness(-1f)
        assertTrue(Settings.System.getInt(app.contentResolver, Settings.System.SCREEN_BRIGHTNESS) > 0)
    }
}
