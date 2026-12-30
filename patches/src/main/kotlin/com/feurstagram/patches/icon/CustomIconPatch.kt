package com.feurstagram.patches.icon

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.resourcePatch
import app.morphe.util.asSequence
import com.feurstagram.patches.shared.Constants.COMPATIBILITY_INSTAGRAM
import org.w3c.dom.Element

/** Folder of the icon images bundled in the patch jar. */
private const val SOURCE = "feurstagram/icon"

/** Resource name of the new launcher icon, unlikely to clash with Instagram's own. */
private const val ICON = "feurstagram_icon"

private val DENSITIES = listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")

/** Instagram logos replaced by the image of the same folder and name under brand/. */
private val BRAND_IMAGES = listOf(
    "drawable-night-xxhdpi/instagram_wordmark_ig_wordmark_r3_finalize_v1",
    "drawable-xhdpi/survey_logo",
    "drawable-xxhdpi/direct_notification_icon",
    "drawable-xxhdpi/ig_logo",
    "drawable-xxhdpi/instagram",
    "drawable-xxhdpi/instagram_black",
    "drawable-xxhdpi/instagram_white",
    "drawable-xxhdpi/instagram_wordmark_ig_wordmark_r3_finalize_v1",
    "drawable-xxhdpi/nametag_card_glyph",
    "drawable-xxhdpi/notification_icon",
    "drawable-xxhdpi/nux_dayone_landing_logo",
    "mipmap-hdpi/project_aura_ig_logo_fg",
    "mipmap-mdpi/project_aura_ig_logo_fg",
    "mipmap-xhdpi/project_aura_ig_logo_fg",
    "mipmap-xxhdpi/project_aura_ig_logo_fg",
    "mipmap-xxxhdpi/project_aura_ig_logo_fg",
)

// Replaces Instagram's launcher icon with the bundled Just a Game one: a
// plain PNG per density for older launchers, plus an adaptive icon (navy
// background, image foreground, monochrome layer for Android 13 themed icons)
// for Android 8 and later. Also replaces the logos Instagram shows in the status
// bar, on the splash screen and in the app. Images come from .github/make_icons.py.
@Suppress("unused")
val customIconPatch = resourcePatch(
    name = "Custom icon",
    description = "Replaces the launcher, round, themed and notification icons and the in-app logos with the Just a Game ones.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)

    execute {
        fun bundled(name: String): ByteArray =
            object {}.javaClass.classLoader.getResourceAsStream("$SOURCE/$name")?.use { it.readBytes() }
                ?: throw PatchException("$SOURCE/$name is missing from the patch bundle")

        fun write(path: String, bytes: ByteArray) {
            val target = get(path)
            target.parentFile.mkdirs()
            target.writeBytes(bytes)
        }

        DENSITIES.forEach { density ->
            write("res/mipmap-$density/$ICON.png", bundled("ic_$density.png"))
        }
        write("res/drawable-nodpi/${ICON}_foreground.png", bundled("ic_foreground.png"))
        write("res/drawable-nodpi/${ICON}_monochrome.png", bundled("ic_monochrome.png"))
        // Overwrite Instagram's own logos in place, so everything that draws them
        // (its notifications, splash screen, home header) shows the new ones.
        BRAND_IMAGES.forEach { image ->
            val folder = image.substringBefore('/')
            val name = image.substringAfter('/')
            val originals = get("res/$folder").listFiles()?.filter { it.nameWithoutExtension == name }.orEmpty()
            if (originals.isEmpty()) return@forEach // gone from this Instagram version
            originals.forEach { it.delete() }
            write("res/$image.png", bundled("brand/$image.png"))
        }
        write(
            "res/mipmap-anydpi-v26/$ICON.xml",
            """
            <?xml version="1.0" encoding="utf-8"?>
            <adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
                <background><color android:color="#081944"/></background>
                <foreground android:drawable="@drawable/${ICON}_foreground"/>
                <monochrome android:drawable="@drawable/${ICON}_monochrome"/>
            </adaptive-icon>
            """.trimIndent().toByteArray(),
        )

        document("AndroidManifest.xml").use { document ->
            fun Element.useIcon() {
                setAttribute("android:icon", "@mipmap/$ICON")
                setAttribute("android:roundIcon", "@mipmap/$ICON")
            }

            val application = document.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("AndroidManifest.xml has no <application>")
            application.useIcon()

            // Launcher entries may carry their own icon, which would win over the
            // application's: point every one of them at the new icon too.
            listOf("activity", "activity-alias").forEach { tag ->
                document.getElementsByTagName(tag).asSequence().map { it as Element }
                    .filter { component ->
                        component.getElementsByTagName("category").asSequence().any {
                            (it as Element).getAttribute("android:name") == "android.intent.category.LAUNCHER"
                        }
                    }
                    .forEach { it.useIcon() }
            }
        }
    }
}
