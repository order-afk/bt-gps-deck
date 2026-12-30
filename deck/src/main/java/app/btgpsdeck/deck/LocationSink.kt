package app.btgpsdeck.deck

import app.btgpsdeck.core.Fix

/** Where positions go so that the map app can see them. */
interface LocationSink {
    /** [Fix.ageMs] is the age of [fix] at [receivedAtElapsedNanos], a value of `SystemClock.elapsedRealtimeNanos()`. */
    fun publish(fix: Fix, receivedAtElapsedNanos: Long): SinkResult

    /** The last position is too old to use, and there is no newer one. */
    fun stop()
}

enum class SinkResult {
    OK,

    /** This app is not chosen as the mock location app in the developer options. */
    NOT_ALLOWED,

    /** The tablet's own location is switched off. Android then takes positions without a word and gives them to nobody. */
    LOCATION_OFF,
}
