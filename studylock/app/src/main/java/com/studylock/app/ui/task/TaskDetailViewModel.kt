package com.studylock.app.ui.task

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studylock.app.data.db.TaskWithDetails
import com.studylock.app.data.files.FileStore
import com.studylock.app.data.repo.TaskRepository
import com.studylock.app.verification.ProofSubmitter
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TaskDetailViewModel(
    private val taskId: Long,
    private val tasks: TaskRepository,
    private val submitter: ProofSubmitter,
    val fileStore: FileStore,
) : ViewModel() {

    val task: StateFlow<TaskWithDetails?> =
        tasks.observeTask(taskId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun canDelete(t: TaskWithDetails) = tasks.canDelete(t.task)

    fun submitGalleryImage(uri: Uri) = submitter.submitGalleryImage(taskId, uri)

    fun delete(onDeleted: () -> Unit) {
        viewModelScope.launch { if (tasks.deleteTask(taskId)) onDeleted() }
    }
}
