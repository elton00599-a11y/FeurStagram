package com.studylock.app.blocking

/** Snapshot the blockers read on every foreground-app change. Cheap to copy, safe to read from any thread. */
data class LockSnapshot(
    /** Active tasks that still lack accepted proof. */
    val outstandingTasks: Int,
    val blockedPackages: Set<String>,
) {
    val isLocked: Boolean get() = outstandingTasks > 0 && blockedPackages.isNotEmpty()

    companion object {
        val UNLOCKED = LockSnapshot(0, emptySet())
    }
}

/** Pure decision logic, kept free of Android types so it is unit-tested on the JVM. */
object BlockingPolicy {

    /**
     * Packages that must never be blocked even if the user selects them: StudyLock itself,
     * the system UI and anything needed in an emergency.
     */
    val NEVER_BLOCK: Set<String> = setOf(
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.android.emergency",
        "com.google.android.apps.safetyhub",
        "com.android.server.telecom",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
    )

    fun shouldBlock(packageName: String?, snapshot: LockSnapshot, ownPackage: String): Boolean {
        if (packageName.isNullOrEmpty()) return false
        if (packageName == ownPackage) return false
        if (packageName in NEVER_BLOCK) return false
        return snapshot.isLocked && packageName in snapshot.blockedPackages
    }

    /** Whether the user may add this package to the block list at all. */
    fun isSelectable(packageName: String, ownPackage: String, homePackages: Set<String>): Boolean =
        packageName != ownPackage && packageName !in NEVER_BLOCK && packageName !in homePackages

    /** Common distractions, pre-highlighted in the picker when installed. */
    val SUGGESTED: Set<String> = setOf(
        "com.google.android.youtube",
        "com.instagram.android",
        "com.facebook.katana",
        "com.facebook.lite",
        "com.zhiliaoapp.musically",   // TikTok
        "com.ss.android.ugc.trill",   // TikTok (some regions)
        "com.snapchat.android",
        "com.twitter.android",        // X
        "com.reddit.frontpage",
        "com.pinterest",
        "tv.twitch.android.app",
        "com.discord",
        "com.netflix.mediaclient",
        "com.roblox.client",
    )
}
