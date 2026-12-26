package app.btgpsdeck.deck.setup

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED
import android.speech.tts.Voice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** An engine may unpack its voices when it starts for the first time, but it must not hold up the setup for good. */
private const val ENGINE_LIMIT_MS = 10_000L

private val TURKISH: Locale = Locale.forLanguageTag("tr")

/**
 * Whether the tablet's default speech engine can speak Turkish without the internet. Organic Maps always takes the
 * default engine, so another one that is merely installed does not help.
 */
suspend fun hasTurkishVoice(context: Context, blocking: CoroutineDispatcher = Dispatchers.IO): Boolean {
    val status = CompletableDeferred<Int>()
    val engine = TextToSpeech(context.applicationContext) { status.complete(it) }
    try {
        val answer = withTimeoutOrNull(ENGINE_LIMIT_MS) { status.await() }
        return answer == TextToSpeech.SUCCESS && withContext(blocking) { engine.speaksTurkish() }
    } finally {
        engine.shutdown()
    }
}

private fun TextToSpeech.speaksTurkish(): Boolean = try {
    // The first question is the one that Organic Maps asks. Some engines answer it with yes for every language, so the
    // list of voices has the last word, unless the engine has no list.
    val voices = voices.orEmpty()
    isLanguageAvailable(TURKISH) >= TextToSpeech.LANG_AVAILABLE && (voices.isEmpty() || voices.any { it.isTurkish() })
} catch (_: IllegalArgumentException) {
    false // The engine is broken inside. Organic Maps treats this answer the same way.
}

private fun Voice.isTurkish() =
    // Engines use the short or the long code.
    (locale.language == "tr" || locale.language == "tur") &&
        !isNetworkConnectionRequired && KEY_FEATURE_NOT_INSTALLED !in features.orEmpty()
