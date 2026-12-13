package com.studylock.app.verification

import com.studylock.app.data.db.ProofType
import com.studylock.app.data.db.ProofVerdict
import com.studylock.app.data.db.TaskEntity
import com.studylock.app.data.repo.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Outcome of checking one proof. [Inconclusive] leaves the task pending without storing a verdict. */
sealed interface VerificationOutcome {
    data class Decided(val verdict: ProofVerdict, val note: String, val aiVerified: Boolean) : VerificationOutcome
    data class Inconclusive(val message: String) : VerificationOutcome
}

/**
 * Runs the checks for each proof type:
 *  - PHOTO: on-device image heuristics, then (if configured) the AI vision check.
 *  - DOCUMENT (PDF): must open and have pages; page 1 goes through the same image checks.
 *  - VOICE_NOTE: must be a playable recording of at least [MIN_VOICE_MS].
 */
class ProofVerifier(
    private val vision: HomeworkVisionChecker,
    private val settings: () -> Settings,
) {

    suspend fun verify(task: TaskEntity, type: ProofType, file: File): VerificationOutcome =
        withContext(Dispatchers.Default) {
            when (type) {
                ProofType.PHOTO -> verifyPhoto(task, file)
                ProofType.DOCUMENT -> verifyPdf(task, file)
                ProofType.VOICE_NOTE -> verifyVoice(file)
            }
        }

    private suspend fun verifyPhoto(task: TaskEntity, file: File): VerificationOutcome {
        val bitmap = MediaInspector.decodeSampled(file, maxSide = 2048)
            ?: return reject("The photo could not be read. Please take it again.")
        val heuristic = ImageHeuristics.evaluate(MediaInspector.heuristics(bitmap))
        if (heuristic is ImageHeuristics.Result.Rejected) return reject(heuristic.reason)
        return aiCheck(task, MediaInspector.toJpeg(bitmap), "Photo")
    }

    private suspend fun verifyPdf(task: TaskEntity, file: File): VerificationOutcome {
        val info = try {
            MediaInspector.inspectPdf(file)
        } catch (e: Exception) { // IOException, SecurityException (encrypted)
            return reject("This PDF can't be opened. Export it again without a password.")
        }
        val page = info.firstPage
        if (info.pageCount == 0 || page == null) return reject("The PDF has no pages.")
        val heuristic = ImageHeuristics.evaluate(MediaInspector.heuristics(page))
        if (heuristic is ImageHeuristics.Result.Rejected) return reject("The first page of the PDF looks empty.")
        return aiCheck(task, MediaInspector.toJpeg(page), "PDF (${info.pageCount} pages)")
    }

    private fun verifyVoice(file: File): VerificationOutcome {
        val ms = MediaInspector.audioDurationMs(file)
        if (ms < MIN_VOICE_MS) {
            return reject("The recording is ${ms / 1000}s long. Record at least ${MIN_VOICE_MS / 1000}s.")
        }
        return VerificationOutcome.Decided(ProofVerdict.ACCEPTED, "Voice note, ${ms / 1000}s", aiVerified = false)
    }

    private suspend fun aiCheck(task: TaskEntity, jpeg: ByteArray, label: String): VerificationOutcome {
        val s = settings()
        if (!vision.isAvailable || !s.aiCheckEnabled) {
            return VerificationOutcome.Decided(ProofVerdict.ACCEPTED, "$label passed on-device checks", aiVerified = false)
        }
        return when (val r = vision.check(jpeg, task.title, task.description)) {
            is VisionResult.Verdict ->
                if (r.showsCompletedWork && r.confidence >= MIN_AI_CONFIDENCE) {
                    VerificationOutcome.Decided(ProofVerdict.ACCEPTED, "$label verified by AI: ${r.reason}", aiVerified = true)
                } else {
                    reject("AI check: ${r.reason}")
                }
            is VisionResult.Unavailable ->
                if (s.requireAiWhenUnavailable) {
                    VerificationOutcome.Inconclusive("${r.reason}. Your proof was kept; try again when you're online.")
                } else {
                    VerificationOutcome.Decided(
                        ProofVerdict.ACCEPTED, "$label passed on-device checks (AI check skipped: ${r.reason})", aiVerified = false,
                    )
                }
        }
    }

    private fun reject(reason: String) = VerificationOutcome.Decided(ProofVerdict.REJECTED, reason, aiVerified = false)

    companion object {
        const val MIN_VOICE_MS = 10_000L
        const val MIN_AI_CONFIDENCE = 0.6
    }
}
