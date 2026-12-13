package com.studylock.app.blocking

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

/** Starts the monitor service when the lock turns on and stops it when everything is done. */
class BlockingController(
    private val context: Context,
    private val lockState: LockStateHolder,
    scope: CoroutineScope,
) {
    init {
        scope.launch {
            lockState.snapshot.distinctUntilChangedBy { it.isLocked }.collect { ensureState() }
        }
    }

    fun ensureState() {
        if (lockState.snapshot.value.isLocked) BlockerMonitorService.start(context)
        else BlockerMonitorService.stop(context)
    }
}
