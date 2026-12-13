package com.studylock.app.ui.task

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studylock.app.data.db.ReferenceType
import com.studylock.app.data.repo.DraftReference
import com.studylock.app.data.repo.TaskRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DraftRefUi(val ref: DraftReference, val label: String)

data class AddTaskState(
    val title: String = "",
    val description: String = "",
    val references: List<DraftRefUi> = emptyList(),
    val saving: Boolean = false,
    val error: String? = null,
    val saved: Boolean = false,
)

class AddTaskViewModel(private val tasks: TaskRepository) : ViewModel() {
    private val _state = MutableStateFlow(AddTaskState())
    val state: StateFlow<AddTaskState> = _state.asStateFlow()

    fun setTitle(v: String) = _state.update { it.copy(title = v, error = null) }
    fun setDescription(v: String) = _state.update { it.copy(description = v) }

    fun addFile(uri: Uri, mimeType: String?, displayName: String) {
        val type = if (mimeType == "application/pdf") ReferenceType.PDF else ReferenceType.IMAGE
        _state.update { it.copy(references = it.references + DraftRefUi(DraftReference.FileRef(uri, type), displayName)) }
    }

    fun addNote(title: String, body: String) {
        if (body.isBlank()) return
        _state.update { it.copy(references = it.references + DraftRefUi(DraftReference.Note(title, body), title.ifBlank { "Note" })) }
    }

    fun removeReference(index: Int) = _state.update {
        it.copy(references = it.references.toMutableList().apply { removeAt(index) })
    }

    fun save() {
        val s = _state.value
        if (s.title.isBlank()) { _state.update { it.copy(error = "Give the task a title") }; return }
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                tasks.addTask(s.title, s.description, s.references.map { it.ref })
                _state.update { it.copy(saving = false, saved = true) }
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, error = "Couldn't save: ${e.message}") }
            }
        }
    }
}
