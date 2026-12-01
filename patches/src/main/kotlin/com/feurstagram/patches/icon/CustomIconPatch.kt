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

// Replaces Instagram's launcher icon with the bundled Background Changer one: a
// plain PNG per density for older launchers, plus an adaptive icon (black
// background, image foreground, monochrome layer for Android 13 themed icons)
// for Android 8 and later. Also adds a white status bar glyph of the same shape
// that the extension's own notifications use.
@Suppress("unused")
val customIconPatch = resourcePatch(
    name = "Custom icon",
    description = "Replaces the launcher, round and themed icons with the Background Changer icon.",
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
        write(
            "res/drawable/${ICON}_notification.xml",
            """
            <?xml version="1.0" encoding="utf-8"?>
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="24dp" android:height="24dp"
                android:viewportWidth="24" android:viewportHeight="24">
                <path android:fillColor="#FFFFFFFF"
                    android:pathData="M12,3a9,9 0,1 0,0.001 0z"/>
            </vector>
            """.trimIndent().toByteArray(),
        )
        write(
            "res/mipmap-anydpi-v26/$ICON.xml",
            """
            <?xml version="1.0" encoding="utf-8"?>
            <adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
                <background android:drawable="@android:color/black"/>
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
