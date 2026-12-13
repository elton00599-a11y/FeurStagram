package com.studylock.app.ui.home

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studylock.app.blocking.AppBlockerAccessibilityService
import com.studylock.app.blocking.LockSnapshot
import com.studylock.app.blocking.LockStateHolder
import com.studylock.app.data.db.TaskWithDetails
import com.studylock.app.data.repo.TaskRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(
    private val app: Application,
    private val tasks: TaskRepository,
    lockState: LockStateHolder,
) : ViewModel() {

    val tasksList: StateFlow<List<TaskWithDetails>?> =
        tasks.observeActiveTasks().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val lock: StateFlow<LockSnapshot> = lockState.snapshot

    private val _blockingReady = MutableStateFlow(true)
    val blockingReady: StateFlow<Boolean> = _blockingReady.asStateFlow()

    /** Re-read on every resume: the user may have just toggled a permission in Settings. */
    fun refreshPermissions() {
        // The accessibility service is the only detector the system restarts by itself after
        // StudyLock's process is killed, so it is required, not optional.
        _blockingReady.value = AppBlockerAccessibilityService.isEnabled(app)
    }

    fun finishSession() {
        viewModelScope.launch { tasks.finishSession() }
    }
}
