package app.btgpsdeck.core

/** One GPS position. A value the phone did not measure is null, never a guess. */
data class Fix(
    val latitude: Double,
    val longitude: Double,
    val altitudeM: Double?,
    val speedMps: Float?,
    val bearingDeg: Float?,
    val accuracyM: Float,
    /** Age when it was sent. The devices share no clock, so a time of day would mean nothing. */
    val ageMs: Long,
)

/** What the phone's GPS is doing, so that the deck can say why there is no position. */
enum class GpsState { SEARCHING, FIXED, DISABLED, NO_PERMISSION }

/** One message from the phone. [seq] rises within a connection and starts again with the next one. */
sealed interface Frame {
    val seq: Long

    /** The phone's `SystemClock.elapsedRealtime()`. It starts again when the phone restarts. */
    val sentAtMs: Long

    data class Position(override val seq: Long, override val sentAtMs: Long, val fix: Fix) : Frame

    data class Heartbeat(override val seq: Long, override val sentAtMs: Long, val gps: GpsState) : Frame
}
