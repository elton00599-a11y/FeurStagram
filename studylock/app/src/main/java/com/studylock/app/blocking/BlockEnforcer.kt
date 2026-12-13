package com.studylock.app.blocking

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import com.studylock.app.ui.BlockedActivity

/**
 * Sends the user to StudyLock's block screen. Shared by both detectors so that the
 * accessibility service and the usage-stats monitor never launch the screen twice for one open.
 */
object BlockEnforcer {
    private const val TAG = "BlockEnforcer"
    private const val DEBOUNCE_MS = 1_000L

    @Volatile private var lastPackage: String? = null
    @Volatile private var lastAt = 0L

    fun enforce(context: Context, blockedPackage: String) {
        val now = SystemClock.elapsedRealtime()
        synchronized(this) {
            if (blockedPackage == lastPackage && now - lastAt < DEBOUNCE_MS) return
            lastPackage = blockedPackage
            lastAt = now
        }
        Log.i(TAG, "Blocking $blockedPackage")
        val intent = Intent(context, BlockedActivity::class.java)
            .putExtra(BlockedActivity.EXTRA_PACKAGE, blockedPackage)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
            )
        try {
            context.startActivity(intent)
        } catch (e: RuntimeException) {
            // Background activity start denied (monitor fallback without overlay permission).
            Log.w(TAG, "Could not open block screen", e)
        }
    }
}
