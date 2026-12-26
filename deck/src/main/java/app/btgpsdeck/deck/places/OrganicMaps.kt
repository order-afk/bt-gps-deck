package app.btgpsdeck.deck.places

import android.content.Context
import android.content.Intent
import android.net.Uri
import app.btgpsdeck.deck.MapLauncher
import app.btgpsdeck.deck.Place

/**
 * The same app under two names, see `productFlavors` in its `android/app/build.gradle`: the first one comes from
 * F-Droid and AppGallery, the second one is the APK from its own site. The manifest has to list both under `queries`.
 */
private val PACKAGES = listOf("app.organicmaps", "app.organicmaps.web")

class OrganicMaps(private val context: Context) : MapLauncher {
    fun isInstalled() = launchIntent() != null

    /** Brings the map to the front as it is, with the route that may be running. */
    override fun openMap(): Boolean {
        // The home screen names no package. Without this difference Android sees the same start and only switches over.
        context.startActivity((launchIntent() ?: return false).setPackage(null))
        return true
    }

    /**
     * Shows the place with its route button, and Organic Maps then starts from where the car is. Its `om://route` link
     * looks shorter but needs more taps, because it starts from a fixed point and Organic Maps does not guide from there.
     */
    override fun openPlace(place: Place): Boolean {
        val installed = launchIntent()?.component?.packageName ?: return false
        val show = Intent(Intent.ACTION_VIEW, Uri.parse(geoLink(place))).setPackage(installed)
        context.startActivity(show.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    private fun launchIntent() = PACKAGES.firstNotNullOfOrNull(context.packageManager::getLaunchIntentForPackage)
}

internal fun geoLink(place: Place): String {
    val point = formatCoordinates(place.latitude, place.longitude)
    // Uri.encode leaves parentheses alone, but Organic Maps takes the last one as the beginning of the name.
    val name = Uri.encode(place.name).replace("(", "%28").replace(")", "%29")
    return "geo:$point?q=$point($name)"
}
