package app.btgpsdeck.core

object ReconnectPolicy {
    private val delaysMs = longArrayOf(1000, 2000, 4000, 8000, 15_000)

    /** How long to wait before the next try. [attempt] starts at 0. */
    fun delayMs(attempt: Int): Long = delaysMs[attempt.coerceIn(delaysMs.indices)]
}
