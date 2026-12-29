package app.btgpsdeck.core

/** Two limits, so that a battery that sits right at one of them does not make the warning come and go. */
class HeatPolicy {
    private var hot = false

    /** In tenths of a degree, the way Android reports the battery. True: show the warning. */
    fun onTemperature(tenthsCelsius: Int): Boolean {
        hot = tenthsCelsius >= if (hot) CLEAR_BELOW else WARN_FROM
        return hot
    }

    private companion object {
        const val WARN_FROM = 450
        const val CLEAR_BELOW = 430
    }
}
