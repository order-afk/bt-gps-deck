package app.btgpsdeck.deck

import kotlinx.coroutines.flow.Flow

/** A destination that the user saved. The [name] is also what it is found by. */
data class Place(val name: String, val latitude: Double, val longitude: Double)

interface PlaceStore {
    val places: Flow<List<Place>>

    /** Replaces the place with the same name, if there is one. */
    suspend fun save(place: Place)
    suspend fun remove(name: String)
}

/** Hands over to the map app. False: it is not installed, and nothing happened. */
interface MapLauncher {
    fun openMap(): Boolean
    fun openPlace(place: Place): Boolean
}
