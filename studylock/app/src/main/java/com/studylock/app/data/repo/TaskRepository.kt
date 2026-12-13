package com.studylock.app.data.repo

import android.net.Uri
import com.studylock.app.data.db.ProofEntity
import com.studylock.app.data.db.ProofVerdict
import com.studylock.app.data.db.ReferenceEntity
import com.studylock.app.data.db.ReferenceType
import com.studylock.app.data.db.StudyLockDatabase
import com.studylock.app.data.db.TaskEntity
import com.studylock.app.data.db.TaskStatus
import com.studylock.app.data.db.TaskWithDetails
import com.studylock.app.data.files.FileStore
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

/** A reference the user picked in the "new task" form, before it is copied into storage. */
sealed interface DraftReference {
    data class FileRef(val uri: Uri, val type: ReferenceType) : DraftReference
    data class Note(val title: String, val body: String) : DraftReference
}

class TaskRepository(
    private val db: StudyLockDatabase,
    private val files: FileStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.taskDao()

    fun observeActiveTasks(): Flow<List<TaskWithDetails>> = dao.observeActiveTasks()
    fun observeTask(id: Long): Flow<TaskWithDetails?> = dao.observeTask(id)
    fun observeOutstandingCount(): Flow<Int> = dao.observeOutstandingCount()

    suspend fun addTask(title: String, description: String, references: List<DraftReference>): Long {
        require(title.isNotBlank()) { "Title is required" }
        // Copy files first (slow, may fail) so the DB transaction stays short.
        val prepared = references.map { ref ->
            when (ref) {
                is DraftReference.FileRef -> {
                    val imported = files.import(ref.uri, files.referencesDir)
                    ReferenceEntity(
                        taskId = 0, type = ref.type, label = imported.displayName,
                        filePath = imported.file.absolutePath, mimeType = imported.mimeType,
                    )
                }
                is DraftReference.Note -> ReferenceEntity(
                    taskId = 0, type = ReferenceType.TEXT_NOTE,
                    label = ref.title.ifBlank { "Note" }, text = ref.body,
                )
            }
        }
        return db.withTransaction {
            val id = dao.insertTask(
                TaskEntity(title = title.trim(), description = description.trim(), createdAt = clock())
            )
            if (prepared.isNotEmpty()) dao.insertReferences(prepared.map { it.copy(taskId = id) })
            id
        }
    }

    suspend fun getTask(id: Long): TaskEntity? = dao.getTask(id)

    suspend fun markVerifying(taskId: Long) =
        dao.updateStatus(taskId, TaskStatus.VERIFYING, null, null)

    suspend fun markVerificationFailed(taskId: Long, message: String) =
        dao.updateStatus(taskId, TaskStatus.PENDING, message, null)

    /**
     * The only way a task becomes COMPLETED: a proof row and the status change are written together.
     * A rejected proof is stored too (for history) and flips the task to REJECTED.
     */
    suspend fun recordProof(proof: ProofEntity) {
        db.withTransaction {
            dao.insertProof(proof)
            when (proof.verdict) {
                ProofVerdict.ACCEPTED ->
                    dao.updateStatus(proof.taskId, TaskStatus.COMPLETED, null, clock())
                ProofVerdict.REJECTED ->
                    dao.updateStatus(proof.taskId, TaskStatus.REJECTED, proof.verificationNote, null)
            }
        }
    }

    /** Called on app start: a check that was running when the process died must be redone. */
    suspend fun recoverInterruptedVerifications() = dao.resetInterruptedVerifications()

    /** Ends the current session; returns how many tasks were archived. */
    suspend fun finishSession(): Int = dao.archiveCompleted()

    /**
     * A pending task can only be deleted shortly after it was created (to fix a typo).
     * Otherwise deleting homework would be a one-tap way around the lock.
     */
    fun canDelete(task: TaskEntity): Boolean =
        task.status == TaskStatus.COMPLETED || clock() - task.createdAt <= DELETE_GRACE_MS

    suspend fun deleteTask(taskId: Long): Boolean {
        val task = dao.getTask(taskId) ?: return false
        if (!canDelete(task)) return false
        val paths = dao.filesOfTask(taskId)
        dao.deleteTask(taskId)
        paths.forEach(files::delete)
        return true
    }

    companion object {
        const val DELETE_GRACE_MS = 5 * 60 * 1000L
    }
}
