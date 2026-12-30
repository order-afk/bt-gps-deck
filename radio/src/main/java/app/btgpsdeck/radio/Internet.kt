package app.btgpsdeck.radio

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URISyntaxException

private const val ANSWER_WITHIN_MS = 4000

internal interface Internet {
    /** The network that is used, and again whenever that changes. Null: there is none. */
    fun networks(): Flow<Long?>

    /**
     * Whether anybody but [silent] answers. In a tunnel the tablet keeps its Wi-Fi, as it is the phone that has lost its
     * network. Android then goes on to say that there is one.
     */
    suspend fun answersWithout(silent: Station): Boolean
}

/** [others] are the ones to ask, as this app has no business with any other server. */
internal class AndroidInternet(context: Context, private val others: () -> List<Station>) : Internet {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    override fun networks(): Flow<Long?> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = run { trySend(network.networkHandle); Unit }
            override fun onLost(network: Network) = run { trySend(null); Unit }
        }
        trySend(connectivity.activeNetwork?.networkHandle)
        connectivity.registerDefaultNetworkCallback(callback)
        awaitClose { connectivity.unregisterNetworkCallback(callback) }
    }.buffer(Channel.CONFLATED)

    override suspend fun answersWithout(silent: Station): Boolean {
        val own = addressOf(silent)
        val asked = (others().mapNotNull(::addressOf).filter { it.first != own?.first }.distinct().take(2) + (API_HOST to 443))
        val answers = Channel<Boolean>(asked.size)
        // Looking up a name cannot be interrupted and can take half a minute, so nobody waits for these to end.
        val asking = CoroutineScope(Dispatchers.IO)
        for ((host, port) in asked) asking.launch { answers.send(answers(host, port)) }
        return withTimeoutOrNull(ANSWER_WITHIN_MS + 1000L) {
            repeat(asked.size) { if (answers.receive()) return@withTimeoutOrNull true }
            false
        } ?: false
    }

    private fun answers(host: String, port: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(host, port), ANSWER_WITHIN_MS) }
        true
    } catch (_: IOException) {
        false
    }

    private fun addressOf(station: Station): Pair<String, Int>? = try {
        val uri = URI(station.url)
        uri.host?.let { it to if (uri.port > 0) uri.port else if (uri.scheme == "https") 443 else 80 }
    } catch (_: URISyntaxException) {
        null
    }
}
