package app.btgpsdeck.deck.link

/** The service ends when [DriveEnd.seemsOver] has been true for this long. */
const val DRIVE_END_DELAY_MS = 30_000L

/**
 * Says when the bridge has nothing left to do, so that it cannot run on a parked car's battery. Phase 3 replaces it
 * with a countdown that the driver sees and can cancel.
 */
class DriveEnd {
    private var hadPower = false

    /** Somebody opened the deck. If the tablet has no power now, it is being used on battery on purpose. */
    fun onOpened() {
        hadPower = false
    }

    fun seemsOver(plugged: Boolean, screenOn: Boolean): Boolean {
        if (plugged) hadPower = true
        return !plugged && (hadPower || !screenOn)
    }
}
