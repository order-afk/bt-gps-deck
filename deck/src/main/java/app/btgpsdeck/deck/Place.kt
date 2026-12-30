package app.btgpsdeck.deck

import kotlinx.coroutines.flow.Flow

/** How many colors there are for places. */
const val PLACE_COLORS = 6

/**
 * A destination that the user saved. The [name] is also what it is found by. Its [color], from 0 to [PLACE_COLORS] - 1,
 * is chosen by the [PlaceStore] and stays, as the driver finds the place by it.
 */
data class Place(val name: String, val latitude: Double, val longitude: Double, val color: Int = 0)

interface PlaceStore {
    val places: Flow<List<Place>>

    /** Replaces the place with the same name, if there is one, and keeps its color. */
    suspend fun save(place: Place)
    suspend fun remove(name: String)
}

/** Hands over to the map app. False: it is not installed, and nothing happened. */
interface MapLauncher {
    fun openMap(): Boolean
    fun openPlace(place: Place): Boolean
}
