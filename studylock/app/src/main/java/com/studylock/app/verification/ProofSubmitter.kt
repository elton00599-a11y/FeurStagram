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


    /** A picture chosen from the gallery: copied into private storage, its date read, then verified. */
    fun submitGalleryImage(taskId: Long, uri: Uri) {
        scope.launch {
            tasks.markVerifying(taskId)
            val imported = try {
                files.import(uri, files.proofsDir)
            } catch (e: Exception) {
                tasks.markVerificationFailed(taskId, "Görsel okunamadı: ${e.message}")
                return@launch
            }
            if (!imported.mimeType.startsWith("image/")) {
                files.delete(imported.file.path)
                tasks.markVerificationFailed(taskId, "Lütfen bir resim seçin.")
                return@launch
            }
            val takenAt = files.imageCreatedAt(uri, imported.file)
            process(taskId, ProofType.GALLERY_IMAGE, imported.file, imported.mimeType, takenAt)
        }
    }

    private suspend fun process(taskId: Long, type: ProofType, file: File, mimeType: String, imageTakenAt: Long? = null) {
        tasks.markVerifying(taskId)
        try {
            val task = tasks.getTask(taskId)
            if (task == null || task.status == TaskStatus.COMPLETED) {
                // Deleted meanwhile, or a double submit after the task was already accepted.
                files.delete(file.path)
                return
            }
            when (val outcome = verifier.verify(task, type, file, imageTakenAt)) {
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
            tasks.markVerificationFailed(taskId, "Kanıt kontrol edilirken bir hata oluştu. Lütfen tekrar deneyin.")
        }
    }
}
