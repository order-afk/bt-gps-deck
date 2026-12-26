package app.btgpsdeck.deck.places

import java.math.RoundingMode

/** `41.0082,28.9784`: with dots in every language, and exact to about 10 cm. */
fun formatCoordinates(latitude: Double, longitude: Double): String = "${latitude.format()},${longitude.format()}"

private fun Double.format(): String {
    val short = toBigDecimal().setScale(6, RoundingMode.HALF_EVEN).stripTrailingZeros()
    return short.setScale(short.scale().coerceAtLeast(1)).toPlainString()
}

/**
 * Latitude and longitude as copied from a map, `41.0082, 28.9784`, or typed the Turkish way, `41,0082 28,9784`. Null
 * when it is not clear which numbers are meant: without decimals `41,28` could be one number or two.
 */
fun parseCoordinates(text: String): Pair<Double, Double>? {
    val match = WITH_DOTS.matchEntire(text.trim()) ?: WITH_COMMAS.matchEntire(text.trim()) ?: return null
    val (latitude, longitude) = match.destructured.toList().map { it.replace(',', '.').toDouble() }
    return (latitude to longitude).takeIf { latitude in -90.0..90.0 && longitude in -180.0..180.0 }
}

private val WITH_DOTS = Regex("""([+-]?[0-9]{1,2}\.[0-9]+)(?:\s*[,;]\s*|\s+)([+-]?[0-9]{1,3}\.[0-9]+)""")
private val WITH_COMMAS = Regex("""([+-]?[0-9]{1,2},[0-9]+)(?:\s*;\s*|,?\s+)([+-]?[0-9]{1,3},[0-9]+)""")
