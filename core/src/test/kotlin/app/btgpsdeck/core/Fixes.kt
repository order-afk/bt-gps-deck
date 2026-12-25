package app.btgpsdeck.core

/** A fix [northM] metres north of a point in Istanbul. */
fun fixAt(
    northM: Double = 0.0,
    ageMs: Long = 0,
    speedMps: Float? = 13.9f,
    bearingDeg: Float? = 0f,
) = Fix(
    latitude = 41.0082 + northM / METRES_PER_DEGREE_OF_LATITUDE,
    longitude = 28.9784,
    altitudeM = 40.5,
    speedMps = speedMps,
    bearingDeg = bearingDeg,
    accuracyM = 4.2f,
    ageMs = ageMs,
)

private const val METRES_PER_DEGREE_OF_LATITUDE = 111_195.0
