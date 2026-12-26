package app.btgpsdeck.deck.places

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.Locale

class CoordinatesTest {
    private val systemLocale = Locale.getDefault()

    @Before
    fun setUp() = Locale.setDefault(Locale.forLanguageTag("tr-TR"))

    @After
    fun tearDown() = Locale.setDefault(systemLocale)

    @Test
    fun `written with a dot on a Turkish tablet`() {
        assertEquals("41,0082", String.format("%.4f", 41.0082)) // What a Turkish locale does if nobody takes care.
        assertEquals("41.0082,28.9784", formatCoordinates(41.0082, 28.9784))
    }

    @Test
    fun `written without exponents and without digits that no GPS can know`() {
        assertEquals("41.008238,-0.00001", formatCoordinates(41.00823765432, -0.00001))
        assertEquals("41.0,0.0", formatCoordinates(41.0, 0.0))
    }

    @Test
    fun `understands what people paste and type`() {
        val expected = 41.0082 to 28.9784
        for (text in listOf(
            "41.0082,28.9784", "41.0082, 28.9784", "  41.0082 28.9784 ", "41.0082; 28.9784",
            "41,0082 28,9784", "41,0082, 28,9784", "41,0082; 28,9784",
        )) {
            assertEquals(text, expected, parseCoordinates(text))
        }
        assertEquals(-33.8568 to -70.5, parseCoordinates("-33.8568,-70.5"))
    }

    @Test
    fun `does not guess`() {
        for (text in listOf(
            "", "Ev", "41.0082", "41,0082", "41,28", "41,0082,28,9784", "91.5,28.9", "41.5,181.5", "41.0,28.9,7.0", "NaN,NaN",
        )) {
            assertNull(text, parseCoordinates(text))
        }
    }

    @Test
    fun `what was written can be read again`() {
        assertEquals(41.0 to 29.0, parseCoordinates(formatCoordinates(41.0, 29.0)))
        assertEquals(41.5 to 29.0, parseCoordinates(formatCoordinates(41.5, 29.0)))
    }
}
