package app.btgpsdeck.deck

/** What the tablet itself is doing. Everything is empty while the bridge does not run. */
data class TabletState(
    val plugged: Boolean = false,
    /** Of the battery, in tenths of a degree Celsius. */
    val temperatureTenths: Int? = null,
    val hot: Boolean = false,
    /** The power is gone, and the bridge ends in this many seconds. Null: not counting down. */
    val parkSeconds: Int? = null,
)
