package com.feurstagram.extension;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;

/**
 * The app's user-facing identity: its name, and the icon resources the Custom
 * icon patch adds to the APK.
 */
final class Brand {
    /** Shown in every screen, toast and notification the extension creates. */
    static final String NAME = "Background Changer";

    private static final String ICON = "feurstagram_icon";
    private static final String ORIGINAL_PACKAGE = "com.instagram.android";

    private Brand() {}

    /** The launcher icon, as Android draws it for this install. Never null. */
    static Drawable appIcon(Context context) {
        int id = resource(context, ICON, "mipmap");
        if (id != 0) {
            try {
                return context.getResources().getDrawable(id, context.getTheme());
            } catch (Resources.NotFoundException ignored) {
                // Fall through to whatever icon the package manager reports.
            }
        }
        return context.getApplicationInfo().loadIcon(context.getPackageManager());
    }

    /** White status bar glyph of the app icon, or the system download arrow if the patch is off. */
    static int notificationIcon(Context context) {
        int id = resource(context, ICON + "_notification", "drawable");
        return id != 0 ? id : android.R.drawable.stat_sys_download;
    }

    /** Looks a resource up under the running package, then under Instagram's (clone builds keep it). */
    private static int resource(Context context, String name, String type) {
        Resources res = context.getResources();
        int id = res.getIdentifier(name, type, context.getPackageName());
        if (id == 0) id = res.getIdentifier(name, type, ORIGINAL_PACKAGE);
        return id;
    }
}
