package app.btgpsdeck.deck.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class CoverTest {
    @Test
    fun `letter on a place is the first one of its name, as a capital of the tablet's language`() {
        val expected = mapOf(
            "Ev" to "E", "iş" to "İ", "ırmak" to "I", "çarşı" to "Ç", "🏠 Ev" to "E", "(eski) ev" to "E", "2. ev" to "2",
            "…" to null, "🏠" to null,
        )
        assertEquals(expected, expected.mapValues { coverLetter(it.key, Locale.forLanguageTag("tr")) })
        assertEquals("I", coverLetter("iş", Locale.ENGLISH))
    }
}
