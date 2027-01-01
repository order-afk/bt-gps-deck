package app.btgpsdeck.deck.places

import android.content.Context
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import androidx.core.content.edit
import app.btgpsdeck.deck.PLACE_COLORS
import app.btgpsdeck.deck.Place
import app.btgpsdeck.deck.PlaceStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val KEY = "places"

/**
 * A handful of places, so one small file is enough. Reading it for the first time is disk work, so it is done by [io], and
 * not by whoever collects [places] or saves.
 */
class SavedPlaces(context: Context, private val io: CoroutineDispatcher = Dispatchers.IO) : PlaceStore {
    private val preferences = context.getSharedPreferences("places", Context.MODE_PRIVATE)

    override val places: Flow<List<Place>> = callbackFlow {
        val listener = OnSharedPreferenceChangeListener { _, _ -> trySend(load()) }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        send(load())
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }.flowOn(io)

    override suspend fun save(place: Place) = withContext(io) {
        val old = load()
        val known = old.find { it.name == place.name }
        if (known != null) {
            store(old.map { if (it == known) place.copy(color = known.color) else it })
        } else {
            // The least used one, and of several the first.
            val color = (0 until PLACE_COLORS).minBy { color -> old.count { it.color == color } }
            store(old + place.copy(color = color))
        }
    }

    override suspend fun remove(name: String) = withContext(io) { store(load().filterNot { it.name == name }) }

    private fun load(): List<Place> {
        val saved = JSONArray(preferences.getString(KEY, null) ?: return emptyList())
        return List(saved.length()) { index ->
            val place = saved.getJSONObject(index)
            // Places saved by the first versions have no color.
            val color = place.optInt("color", index) % PLACE_COLORS
            Place(place.getString("name"), place.getDouble("latitude"), place.getDouble("longitude"), color)
        }
    }

    private fun store(places: List<Place>) {
        val saved = places.map {
            JSONObject().put("name", it.name).put("latitude", it.latitude).put("longitude", it.longitude)
                .put("color", it.color)
        }
        preferences.edit { putString(KEY, JSONArray(saved).toString()) }
    }
}
