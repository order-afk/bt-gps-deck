package app.btgpsdeck.core

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** The upper edge of the sun touches the horizon here, as the air bends its light. */
private const val SUNSET_DEG = -0.833

/**
 * Whether the sun is down at this place and time. This is the short formula of the Astronomical Almanac, which is good
 * to about a minute. [utcMs] is `System.currentTimeMillis()`.
 */
fun isNight(latitude: Double, longitude: Double, utcMs: Long): Boolean {
    val days = (utcMs - 946_728_000_000L) / 86_400_000.0 // since noon on 2000-01-01
    val anomaly = rad(357.529 + 0.98560028 * days)
    val ecliptic = rad(280.459 + 0.98564736 * days + 1.915 * sin(anomaly) + 0.020 * sin(2 * anomaly))
    val tilt = rad(23.439 - 0.00000036 * days)
    val ascension = atan2(cos(tilt) * sin(ecliptic), cos(ecliptic))
    val declination = asin(sin(tilt) * sin(ecliptic))
    val hourAngle = rad((18.697374558 + 24.06570982441908 * days) * 15 + longitude) - ascension
    val lat = rad(latitude)
    val height = asin(sin(lat) * sin(declination) + cos(lat) * cos(declination) * cos(hourAngle))
    return height < rad(SUNSET_DEG)
}

private fun rad(degrees: Double) = Math.toRadians(degrees)
