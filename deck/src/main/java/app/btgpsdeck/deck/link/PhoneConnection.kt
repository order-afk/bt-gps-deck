package app.btgpsdeck.deck.link

import java.io.Closeable

/** Gives a new connection for every try, as a Bluetooth socket cannot be used again. */
fun interface PhoneTransport {
    /** Throws an IOException or SecurityException, like everything in [PhoneConnection]. */
    fun open(): PhoneConnection
}

/** One try to reach the phone. Cancelling [connect] or [read] closes it. Closing it twice is fine. */
interface PhoneConnection : Closeable {
    suspend fun connect()

    /** The number of bytes put into [buffer]. Negative or an IOException: the connection is gone. */
    suspend fun read(buffer: ByteArray): Int
}
