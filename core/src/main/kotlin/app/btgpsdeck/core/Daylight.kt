package app.btgpsdeck.core

import kotlin.math.IEEErem
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** What there is to see outside. In [LOW] light the sun is near the horizon, in the morning or in the evening. */
enum class Light { DAY, LOW, NIGHT }

private const val DAY_FROM_DEG = 8.0
private const val NIGHT_BELOW_DEG = -4.0

/** [heightDeg] is above the horizon. [hourDeg] is 0 when the sun is highest, and negative before: from -180 to 180. */
data class Sun(val heightDeg: Double, val hourDeg: Double) {
    val light: Light
        get() = when {
            heightDeg >= DAY_FROM_DEG -> Light.DAY
            heightDeg >= NIGHT_BELOW_DEG -> Light.LOW
            else -> Light.NIGHT
        }
}

/**
 * Where the sun is, seen from this place at this time. This is the short formula of the Astronomical Almanac, which is
 * good to about a minute. [utcMs] is `System.currentTimeMillis()`.
 */
fun sunAt(latitude: Double, longitude: Double, utcMs: Long): Sun {
    val days = (utcMs - 946_728_000_000L) / 86_400_000.0 // since noon on 2000-01-01
    val anomaly = rad(357.529 + 0.98560028 * days)
    val ecliptic = rad(280.459 + 0.98564736 * days + 1.915 * sin(anomaly) + 0.020 * sin(2 * anomaly))
    val tilt = rad(23.439 - 0.00000036 * days)
    val ascension = atan2(cos(tilt) * sin(ecliptic), cos(ecliptic))
    val declination = asin(sin(tilt) * sin(ecliptic))
    val hourAngle = rad((18.697374558 + 24.06570982441908 * days) * 15 + longitude) - ascension
    val lat = rad(latitude)
    val height = asin(sin(lat) * sin(declination) + cos(lat) * cos(declination) * cos(hourAngle))
    return Sun(Math.toDegrees(height), Math.toDegrees(hourAngle).IEEErem(360.0))
}

private fun rad(degrees: Double) = Math.toRadians(degrees)
