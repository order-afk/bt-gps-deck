package app.btgpsdeck.radio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder

/** The one name of all servers of Radio Browser. */
internal const val API_HOST = "all.api.radio-browser.info"
internal const val USER_AGENT = "BtGpsRadio/0.1"

private const val TIMEOUT_MS = 8000
private const val MOST_RESULTS = 60
private const val HOME = "TR"

/**
 * The free list of stations at radio-browser.info. Its rules for apps: say who you are, take any of the servers behind the
 * common name instead of a fixed one, refer to stations by their UUID, and tell when one is played.
 */
internal class RadioBrowser(private val servers: () -> List<String> = ::findServers) {
    private var known = emptyList<String>()

    /** Without a [name], the ones that are heard most in Turkey. */
    suspend fun search(name: String): List<Station> = withContext(Dispatchers.IO) {
        val what = if (name.isBlank()) "countrycode=$HOME" else "name=" + URLEncoder.encode(name.trim(), "UTF-8")
        val found = ask("json/stations/search?$what&hidebroken=true&order=clickcount&reverse=true&limit=$MOST_RESULTS")
        try {
            JSONArray(found).objects().sortedByDescending { it.optString("countrycode") == HOME }.mapNotNull(::toStation)
        } catch (e: JSONException) {
            throw IOException(e)
        }
    }

    /** The list ranks its stations by this. It counts each station once a day for each address. */
    suspend fun countPlay(station: Station) {
        withContext(Dispatchers.IO) { ask("json/url/" + URLEncoder.encode(station.id, "UTF-8")) }
    }

    private fun toStation(json: JSONObject): Station? {
        val url = json.optString("url_resolved").ifBlank { json.optString("url") }
        val name = json.optString("name").trim()
        if (name.isEmpty() || !url.startsWith("http")) return null
        return Station(json.getString("stationuuid"), name, url, json.optInt("bitrate"), json.optInt("hls") == 1)
    }

    /** A server that does not answer is no reason to give up: the others have the same list. */
    private fun ask(path: String): String {
        if (known.isEmpty()) known = servers().shuffled()
        var problem = IOException("no server")
        for (server in known.take(3)) {
            try {
                return read(URL("$server/$path"))
            } catch (e: IOException) {
                problem = e
                known = known - server
            }
        }
        throw problem
    }

    private fun read(url: URL): String {
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("answer ${connection.responseCode}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}

/** The names behind the addresses, as the certificates are for those. */
private fun findServers(): List<String> = InetAddress.getAllByName(API_HOST)
    .map { it.canonicalHostName }.filter { it.endsWith(".radio-browser.info") }.distinct().map { "https://$it" }
