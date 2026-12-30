package app.btgpsdeck.deck.setup

import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED
import android.speech.tts.Voice
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "tr")
class TabletVoiceTest {
    private val turkish = Locale.forLanguageTag("tr")

    private fun voice(language: String, online: Boolean = false, vararg features: String) = ShadowTextToSpeech.addVoice(
        Voice("$language-$online", Locale.forLanguageTag(language), Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL, online, features.toSet()),
    )

    /** Asks, lets the engine report [status], and checks that nothing keeps the engine alive afterwards. */
    private fun TestScope.ask(status: Int? = TextToSpeech.SUCCESS): Boolean {
        val answer = async { hasVoice(RuntimeEnvironment.getApplication(), StandardTestDispatcher(testScheduler)) }
        runCurrent()
        val engine = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
        status?.let(engine.onInitListener::onInit)
        advanceUntilIdle()
        assertTrue("engine is let go", engine.isShutdown)
        return answer.getCompleted()
    }

    @Test
    fun `engine with a Turkish voice`() = runTest {
        ShadowTextToSpeech.addLanguageAvailability(turkish)
        voice("en-US")
        voice("tr-TR")
        assertTrue(ask())
    }

    @Test
    fun `engine without Turkish`() = runTest {
        voice("en-US")
        assertFalse(ask())
    }

    @Test
    fun `engine that says yes to every language but has no Turkish voice`() = runTest {
        // eSpeak NG does this when the user has switched Turkish off in its settings.
        ShadowTextToSpeech.addLanguageAvailability(turkish)
        voice("en-US")
        assertFalse(ask())
    }

    @Test
    fun `voice that needs the internet or is not downloaded does not count`() = runTest {
        ShadowTextToSpeech.addLanguageAvailability(turkish)
        voice("tr-TR", online = true)
        voice("tr", online = false, KEY_FEATURE_NOT_INSTALLED)
        assertFalse(ask())
    }

    @Test
    fun `engine that cannot list its voices is believed`() = runTest {
        ShadowTextToSpeech.addLanguageAvailability(turkish)
        assertTrue(ask())
    }

    @Test
    @Config(qualifiers = "de")
    fun `voice of the tablet's language counts, and no other`() = runTest {
        ShadowTextToSpeech.addLanguageAvailability(Locale.forLanguageTag("de"))
        ShadowTextToSpeech.addLanguageAvailability(turkish)
        voice("tr-TR")
        assertFalse("Turkish on a German tablet", ask())
        voice("de-DE")
        assertTrue(ask())
    }

    @Test
    fun `no engine at all`() = runTest {
        ShadowTextToSpeech.addLanguageAvailability(turkish)
        assertFalse(ask(TextToSpeech.ERROR))
    }

    @Test
    fun `engine that never answers is given up after ten seconds`() = runTest {
        ShadowTextToSpeech.addLanguageAvailability(turkish)
        assertFalse(ask(status = null))
        assertEquals(10_000, currentTime)
    }
}
