package app.btgpsdeck.deck.places

import android.content.Context
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import androidx.core.content.edit
import app.btgpsdeck.deck.Place
import app.btgpsdeck.deck.PlaceStore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import org.json.JSONArray
import org.json.JSONObject

private const val KEY = "places"

/** A handful of places, so one small file is enough. Use it from the main thread. */
class SavedPlaces(context: Context) : PlaceStore {
    private val preferences = context.getSharedPreferences("places", Context.MODE_PRIVATE)

    override val places: Flow<List<Place>> = callbackFlow {
        val listener = OnSharedPreferenceChangeListener { _, _ -> trySend(load()) }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        send(load())
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    override suspend fun save(place: Place) {
        val old = load()
        val known = old.any { it.name == place.name }
        store(if (known) old.map { if (it.name == place.name) place else it } else old + place)
    }

    override suspend fun remove(name: String) = store(load().filterNot { it.name == name })

    private fun load(): List<Place> {
        val saved = JSONArray(preferences.getString(KEY, null) ?: return emptyList())
        return List(saved.length()) { index ->
            val place = saved.getJSONObject(index)
            Place(place.getString("name"), place.getDouble("latitude"), place.getDouble("longitude"))
        }
    }

    private fun store(places: List<Place>) {
        val saved = places.map {
            JSONObject().put("name", it.name).put("latitude", it.latitude).put("longitude", it.longitude)
        }
        preferences.edit { putString(KEY, JSONArray(saved).toString()) }
    }
}
