package com.studylock.app.blocking

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import com.studylock.app.StudyLockApp

/**
 * Primary blocker. Android delivers TYPE_WINDOW_STATE_CHANGED whenever an activity comes to the
 * front, so a blocked app is covered within a frame or two, with no polling and no battery cost.
 *
 * The service only reads the package name of the new window (canRetrieveWindowContent=false).
 * Apps bound as an accessibility service may start activities from the background, which is
 * what lets it redirect to StudyLock on Android 10+.
 */
class AppBlockerAccessibilityService : AccessibilityService() {

    private val lockState by lazy { (application as StudyLockApp).container.lockState }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (BlockingPolicy.shouldBlock(pkg, lockState.snapshot.value, packageName)) {
            // Push the blocked app away first, then show why.
            performGlobalAction(GLOBAL_ACTION_HOME)
            BlockEnforcer.enforce(this, pkg)
        }
    }

    /**
     * Called when the system (re)binds the service, including after StudyLock's process was killed.
     * Window events that happened while we were dead are lost, so check what is in front right now.
     */
    override fun onServiceConnected() {
        super.onServiceConnected()
        val container = (application as StudyLockApp).container
        container.blockingController.ensureState()
        val current = ForegroundAppDetector.snapshot(this)
        if (BlockingPolicy.shouldBlock(current, lockState.snapshot.value, packageName)) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            BlockEnforcer.enforce(this, current!!)
        }
    }

    override fun onInterrupt() = Unit

    companion object {
        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, AppBlockerAccessibilityService::class.java)
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
        }
    }
}
