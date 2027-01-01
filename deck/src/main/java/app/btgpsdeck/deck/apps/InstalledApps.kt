package app.btgpsdeck.deck.apps

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator

/** Sharp enough for the list, and small enough for a tablet with many apps and little memory. */
private const val ICON_PIXELS = 96

@Immutable
internal class InstalledApp(val name: String, val component: ComponentName, val icon: ImageBitmap)

/** Every app that a home screen would show, in the order of the alphabet of the tablet's language, and without this one. */
internal suspend fun installedApps(
    context: Context, blocking: CoroutineDispatcher = Dispatchers.IO,
): List<InstalledApp> = withContext(blocking) {
    val packages = context.packageManager
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val alphabet = Collator.getInstance(context.resources.configuration.locales[0])
    packages.queryIntentActivities(launcher, 0)
        .filter { it.activityInfo.packageName != context.packageName }
        .map { it.toApp(it.loadLabel(packages).toString(), it.loadIcon(packages).toBitmap(ICON_PIXELS, ICON_PIXELS).asImageBitmap()) }
        .sortedWith(compareBy(alphabet) { it.name })
}

private fun ResolveInfo.toApp(name: String, icon: ImageBitmap) =
    InstalledApp(name, ComponentName(activityInfo.packageName, activityInfo.name), icon)

/** The same start as from a home screen, so an app that is already running comes back as it was. */
internal fun InstalledApp.start(): Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    .setComponent(component)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
