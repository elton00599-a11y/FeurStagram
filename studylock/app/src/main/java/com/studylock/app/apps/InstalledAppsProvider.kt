package com.studylock.app.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.core.graphics.drawable.toBitmap
import com.studylock.app.blocking.BlockingPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledApp(
    val packageName: String,
    val label: String,
    val icon: Bitmap?,
    val suggested: Boolean,
)

/** Lists apps that show up in the launcher, minus anything that must never be blocked. */
class InstalledAppsProvider(private val context: Context) {

    suspend fun launchableApps(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val home = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY
        ).mapTo(HashSet()) { it.activityInfo.packageName }

        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .asSequence()
            .map { it.activityInfo }
            .distinctBy { it.packageName }
            .filter { BlockingPolicy.isSelectable(it.packageName, context.packageName, home) }
            .map { info ->
                InstalledApp(
                    packageName = info.packageName,
                    label = info.loadLabel(pm).toString(),
                    icon = info.loadIcon(pm).toSafeBitmap(),
                    suggested = info.packageName in BlockingPolicy.SUGGESTED,
                )
            }
            .sortedWith(compareByDescending<InstalledApp> { it.suggested }.thenBy { it.label.lowercase() })
            .toList()
    }

    fun labelFor(packageName: String): String = try {
        val pm = context.packageManager
        pm.getApplicationInfo(packageName, 0).loadLabel(pm).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        packageName
    }

    private fun Drawable.toSafeBitmap(): Bitmap? =
        runCatching { toBitmap(ICON_PX, ICON_PX) }.getOrNull()

    private companion object {
        const val ICON_PX = 96
    }
}
