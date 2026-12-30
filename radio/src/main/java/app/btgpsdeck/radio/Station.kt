package app.btgpsdeck.radio

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** [id] is the one of Radio Browser. */
internal data class Station(
    val id: String,
    val name: String,
    val url: String,
    /** In kbit/s. 0: the station does not tell. */
    val bitrate: Int = 0,
    val hls: Boolean = false,
) {
    /** What it takes from the phone's mobile data. Null: not known. */
    val megabytesPerHour: Int? get() = (bitrate * 3600 / 8 / 1000).takeIf { bitrate > 0 }
}

internal fun List<Station>.toJson(): String = JSONArray(
    map { JSONObject().put("id", it.id).put("name", it.name).put("url", it.url).put("bitrate", it.bitrate).put("hls", it.hls) },
).toString()

/** Null: this is not a list of stations. */
internal fun stationsOf(json: String): List<Station>? = try {
    JSONArray(json).objects().map {
        Station(it.getString("id"), it.getString("name"), it.getString("url"), it.optInt("bitrate"), it.optBoolean("hls"))
    }
} catch (_: JSONException) {
    null
}

internal fun JSONArray.objects(): List<JSONObject> = List(length(), ::getJSONObject)
