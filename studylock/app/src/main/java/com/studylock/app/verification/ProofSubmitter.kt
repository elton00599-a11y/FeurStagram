package com.studylock.app.verification

import android.net.Uri
import android.util.Log
import com.studylock.app.data.db.ProofEntity
import com.studylock.app.data.db.ProofType
import com.studylock.app.data.db.TaskStatus
import com.studylock.app.data.files.FileStore
import com.studylock.app.data.repo.TaskRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File

/**
 * Accepts proof from the UI and runs verification in the application scope, so leaving the
 * screen (or rotating) never cancels a check halfway. Progress is visible through the task's
 * status in the database (VERIFYING → COMPLETED / REJECTED / PENDING).
 */
class ProofSubmitter(
    private val tasks: TaskRepository,
    private val files: FileStore,
    private val verifier: ProofVerifier,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    /** [file] must already be inside FileStore.proofsDir (camera and recorder write there directly). */
    fun submitCapturedFile(taskId: Long, type: ProofType, file: File, mimeType: String) {
        scope.launch { process(taskId, type, file, mimeType) }
    }

    fun submitDocument(taskId: Long, uri: Uri) {
        scope.launch {
            tasks.markVerifying(taskId)
            val imported = try {
                files.import(uri, files.proofsDir)
            } catch (e: Exception) {
                tasks.markVerificationFailed(taskId, "Couldn't read that file: ${e.message}")
                return@launch
            }
            if (imported.mimeType != "application/pdf") {
                files.delete(imported.file.path)
                tasks.markVerificationFailed(taskId, "Please choose a PDF document.")
                return@launch
            }
            process(taskId, ProofType.DOCUMENT, imported.file, imported.mimeType)
        }
    }

    private suspend fun process(taskId: Long, type: ProofType, file: File, mimeType: String) {
        tasks.markVerifying(taskId)
        try {
            val task = tasks.getTask(taskId)
            if (task == null || task.status == TaskStatus.COMPLETED) {
                // Deleted meanwhile, or a double submit after the task was already accepted.
                files.delete(file.path)
                return
            }
            when (val outcome = verifier.verify(task, type, file)) {
                is VerificationOutcome.Decided -> tasks.recordProof(
                    ProofEntity(
                        taskId = taskId, type = type, filePath = file.path, mimeType = mimeType,
                        verdict = outcome.verdict, verificationNote = outcome.note,
                        aiVerified = outcome.aiVerified, submittedAt = clock(),
                    )
                )
                is VerificationOutcome.Inconclusive -> {
                    files.delete(file.path)
                    tasks.markVerificationFailed(taskId, outcome.message)
                }
            }
        } catch (e: Exception) {
            Log.e("ProofSubmitter", "Verification crashed", e)
            tasks.markVerificationFailed(taskId, "Something went wrong while checking your proof. Please try again.")
        }
    }
}
