package com.studylock.app.blocking

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.studylock.app.R
import com.studylock.app.StudyLockApp
import com.studylock.app.ui.MainActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Runs as a foreground service for as long as the lock is on. It
 *  1. shows a persistent "N tasks left" notification, and
 *  2. is the fallback detector: if the accessibility service is off it polls UsageStatsManager
 *     for the foreground app and redirects blocked ones (needs Usage access, plus "Display over
 *     other apps" so it may start the block screen from the background).
 */
class BlockerMonitorService : LifecycleService() {

    private val container by lazy { (application as StudyLockApp).container }
    private var pollJob: Job? = null
    private var lastForeground: String? = null
    private var lastQueryEnd = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val snap = container.lockState.snapshot.value
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, buildNotification(snap.outstandingTasks),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
            )
        } catch (e: RuntimeException) {
            Log.w(TAG, "Cannot enter foreground", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (pollJob == null) pollJob = lifecycleScope.launch { observeAndPoll() }
        return START_STICKY
    }

    private suspend fun observeAndPoll() {
        lifecycleScope.launch {
            container.lockState.snapshot.collect { snap ->
                if (!snap.isLocked) {
                    stopSelf()
                } else {
                    getSystemService(NotificationManager::class.java)
                        .notify(NOTIFICATION_ID, buildNotification(snap.outstandingTasks))
                }
            }
        }
        val usm = getSystemService(UsageStatsManager::class.java)
        lastQueryEnd = System.currentTimeMillis() - 5_000
        while (lifecycleScope.isActive) {
            val snap = container.lockState.snapshot.value
            // The accessibility service is faster and exact; poll only when it is unavailable.
            if (snap.isLocked && !AppBlockerAccessibilityService.isEnabled(this) &&
                PermissionChecker.hasUsageAccess(this)
            ) {
                val pkg = currentForegroundPackage(usm)
                if (BlockingPolicy.shouldBlock(pkg, snap, packageName)) BlockEnforcer.enforce(this, pkg!!)
            }
            delay(POLL_INTERVAL_MS)
        }
    }

    /** Replays usage events since the last poll to track which app is in front. */
    private fun currentForegroundPackage(usm: UsageStatsManager): String? {
        val now = System.currentTimeMillis()
        val events = usm.queryEvents(lastQueryEnd, now)
        lastQueryEnd = now
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) lastForeground = e.packageName
        }
        return lastForeground
    }

    private fun buildNotification(remaining: Int): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.monitor_channel_name), NotificationManager.IMPORTANCE_LOW)
                    .apply { description = getString(R.string.monitor_channel_description) }
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_lock)
            .setContentTitle("Apps locked")
            .setContentText(
                if (remaining == 1) "1 task left. Submit proof to unlock."
                else "$remaining tasks left. Submit proof to unlock."
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()
    }

    companion object {
        private const val TAG = "BlockerMonitor"
        private const val CHANNEL_ID = "lock_status"
        private const val NOTIFICATION_ID = 42
        private const val POLL_INTERVAL_MS = 600L

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, BlockerMonitorService::class.java))
            } catch (e: RuntimeException) {
                // ForegroundServiceStartNotAllowedException when started from the background without
                // an exemption. The accessibility service still blocks; we retry on next app open/boot.
                Log.w(TAG, "Monitor not started", e)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BlockerMonitorService::class.java))
        }
    }
}
