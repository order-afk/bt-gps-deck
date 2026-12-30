package app.btgpsdeck.deck.apps

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class InstalledAppsTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    private fun install(name: String, category: String = Intent.CATEGORY_LAUNCHER) {
        val main = ComponentName("test.${name.hashCode()}", "Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(main).nonLocalizedLabel = name
        val filter = IntentFilter(Intent.ACTION_MAIN).apply { addCategory(category) }
        shadowOf(app.packageManager).addIntentFilterForActivity(main, filter)
    }

    @Test
    @Config(qualifiers = "tr")
    fun `lists what a home screen shows, in Turkish order and without the deck itself`() = runTest {
        for (name in listOf("Zil", "Çalar saat", "Sözlük", "Şarkılar", "ısı", "İşler", "Cüzdan", "Dosyalar")) install(name)
        install("Klavye", category = Intent.CATEGORY_DEFAULT)
        val expected = listOf("Cüzdan", "Çalar saat", "Dosyalar", "ısı", "İşler", "Sözlük", "Şarkılar", "Zil")
        assertEquals(expected, installedApps(app, Dispatchers.Unconfined).map { it.name })
    }
}
