package com.studylock.app.blocking

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context

/**
 * Tracks the foreground app from UsageStats events (needs Usage access).
 *
 * The first query looks back [INITIAL_LOOKBACK_MS], not just a few seconds: after StudyLock's process
 * is killed (e.g. swiped out of Recents) and restarted, an app that was opened *before* the restart
 * must still be detected, or it could be used unblocked.
 */
class ForegroundAppDetector(context: Context) {
    private val usm = context.getSystemService(UsageStatsManager::class.java)
    private var lastQueryEnd = 0L
    private var lastForeground: String? = null

    fun currentForeground(): String? {
        val now = System.currentTimeMillis()
        val from = if (lastQueryEnd == 0L) now - INITIAL_LOOKBACK_MS else lastQueryEnd
        val events = usm.queryEvents(from, now)
        lastQueryEnd = now
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) lastForeground = e.packageName
        }
        return lastForeground
    }

    companion object {
        const val INITIAL_LOOKBACK_MS = 6 * 60 * 60 * 1000L

        /** One-off check: which app is in front right now (null without Usage access). */
        fun snapshot(context: Context): String? =
            if (PermissionChecker.hasUsageAccess(context)) ForegroundAppDetector(context).currentForeground() else null
    }
}
