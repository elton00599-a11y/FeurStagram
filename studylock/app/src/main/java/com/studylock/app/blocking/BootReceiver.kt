package com.studylock.app.blocking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.studylock.app.StudyLockApp

/** Restores the lock after a reboot or app update (Application.onCreate wires everything up). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            (context.applicationContext as StudyLockApp).container.blockingController.ensureState()
        }
    }
}
