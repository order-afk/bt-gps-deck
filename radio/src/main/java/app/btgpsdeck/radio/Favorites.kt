package app.btgpsdeck.radio

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The deck shows no more than this. */
internal const val MOST_FAVORITES = 100

/** The stations that the deck shows, in this order. One for the whole app: see [favorites]. */
internal class Favorites(context: Context) {
    private val preferences = context.getSharedPreferences("stations", Context.MODE_PRIVATE)
    private val mutableStations = MutableStateFlow(preferences.getString("favorites", null)?.let(::stationsOf) ?: STARTERS)
    val stations: StateFlow<List<Station>> = mutableStations.asStateFlow()

    /** The one that was on last. */
    var last: String?
        get() = preferences.getString("last", null)
        set(value) = preferences.edit { putString("last", value) }

    /** False: there is no room for another one. */
    fun add(station: Station): Boolean {
        if (stations.value.any { it.id == station.id }) return true
        if (stations.value.size >= MOST_FAVORITES) return false
        save(stations.value + station)
        return true
    }

    fun remove(station: Station) = save(stations.value.filter { it.id != station.id })

    /** By that many places, up if it is negative. */
    fun move(station: Station, by: Int) {
        val from = stations.value.indexOfFirst { it.id == station.id }
        if (from < 0) return
        val next = stations.value.toMutableList()
        next.add((from + by).coerceIn(0, next.lastIndex), next.removeAt(from))
        save(next)
    }

    private fun save(next: List<Station>) {
        preferences.edit { putString("favorites", next.toJson()) }
        mutableStations.value = next
    }
}

private var shared: Favorites? = null

/** The service and the screen look at the same ones. Only for the main thread. */
internal val Context.favorites: Favorites
    get() = shared ?: Favorites(applicationContext).also { shared = it }
