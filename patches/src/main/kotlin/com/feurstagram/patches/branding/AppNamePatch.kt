package com.feurstagram.patches.branding

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.patch.stringOption
import app.morphe.util.asSequence
import app.morphe.util.forEachChildElement
import com.feurstagram.patches.shared.Constants.COMPATIBILITY_INSTAGRAM
import org.w3c.dom.Element

/** The name shown under the launcher icon and everywhere Android lists the app. */
const val APP_NAME = "Background Changer"

// Android reads the app's name from the manifest: the <application> label
// (Settings > Apps, recents, notification headers, permission and battery
// screens, the share sheet) and the label of each launcher entry (the home
// screen and app drawer). Both are set to a literal string, so no localised
// "Instagram" resource can win on any device language.
@Suppress("unused")
val appNamePatch = resourcePatch(
    name = "App name",
    description = "Renames the app to \"$APP_NAME\" on the launcher and every system screen.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)

    val appName by stringOption(
        key = "appName",
        default = APP_NAME,
        title = "App name",
        description = "The name shown on the launcher and in Android's app lists.",
        required = true,
    )

    execute {
        val name = appName!!.trim().ifEmpty { throw PatchException("App name cannot be empty") }

        document("AndroidManifest.xml").use { document ->
            val application = document.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("AndroidManifest.xml has no <application>")
            application.setAttribute("android:label", name)

            // Launcher entries may carry their own label, which wins over the
            // application's on the home screen: point every one of them at it.
            listOf("activity", "activity-alias").forEach { tag ->
                document.getElementsByTagName(tag).asSequence().map { it as Element }
                    .filter { component ->
                        component.getElementsByTagName("category").asSequence().any {
                            (it as Element).getAttribute("android:name") == "android.intent.category.LAUNCHER"
                        }
                    }
                    .forEach { it.setAttribute("android:label", name) }
            }
        }

        // Other system screens (Settings > Accounts, widgets, the sync and
        // sharing labels) read Instagram's own "Instagram" string resources.
        // Rename every string that is exactly the app's name, in every language.
        get("res").listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("values") }
            ?.map { "res/${it.name}/strings.xml" }
            ?.filter { get(it).isFile }
            ?.forEach { path ->
                document(path).use { document ->
                    document.documentElement.forEachChildElement {
                        if (it.nodeName == "string" && it.textContent == "Instagram") {
                            it.textContent = name
                        }
                    }
                }
            }
    }
}
