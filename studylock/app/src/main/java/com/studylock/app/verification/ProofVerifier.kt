package com.studylock.app.verification

import com.studylock.app.data.db.ProofType
import com.studylock.app.data.db.ProofVerdict
import com.studylock.app.data.db.TaskEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Outcome of checking one proof. [Inconclusive] leaves the task locked without storing a verdict. */
sealed interface VerificationOutcome {
    data class Decided(val verdict: ProofVerdict, val note: String, val aiVerified: Boolean) : VerificationOutcome
    data class Inconclusive(val message: String) : VerificationOutcome
}

/**
 * Photo proofs only. A proof is accepted only when Gemini answers exactly "EVET".
 * Every other path (HAYIR, odd answer, no internet, API error, quota, timeout) keeps the lock on.
 */
class ProofVerifier(private val vision: HomeworkVisionChecker) {

    suspend fun verify(task: TaskEntity, type: ProofType, file: File): VerificationOutcome {
        if (type != ProofType.PHOTO) {
            return VerificationOutcome.Inconclusive("Sadece kamerayla çekilmiş fotoğraf kanıt olarak kabul edilir.")
        }
        val prepared = withContext(Dispatchers.Default) { prepare(file) }
        return when (prepared) {
            is Prepared.Rejected -> reject(prepared.reason)
            is Prepared.Image -> when (val r = vision.check(prepared.jpeg, taskText(task))) {
                is VisionResult.Answered ->
                    if (r.approved) VerificationOutcome.Decided(ProofVerdict.ACCEPTED, "Gemini: EVET", aiVerified = true)
                    else reject("Gemini bu fotoğrafı kabul etmedi (cevap: ${r.rawAnswer.take(40)}). Görevin yapıldığını gösteren net bir fotoğraf çekin.")
                is VisionResult.Failed -> VerificationOutcome.Inconclusive(r.reason)
            }
        }
    }

    private sealed interface Prepared {
        class Image(val jpeg: ByteArray) : Prepared
        class Rejected(val reason: String) : Prepared
    }

    private fun prepare(file: File): Prepared {
        val bitmap = MediaInspector.decodeSampled(file, maxSide = GeminiVisionChecker.MAX_IMAGE_SIDE * 2)
            ?: return Prepared.Rejected("Fotoğraf okunamadı. Lütfen tekrar çekin.")
        // Cheap pre-filter: a black or blank picture is rejected without spending free quota.
        // It can only reject, never accept.
        val heuristic = ImageHeuristics.evaluate(MediaInspector.heuristics(bitmap))
        if (heuristic is ImageHeuristics.Result.Rejected) return Prepared.Rejected(heuristic.reason)
        // Downscale so the longest side is at most 1024 px before sending.
        return Prepared.Image(MediaInspector.toJpeg(bitmap, maxSide = GeminiVisionChecker.MAX_IMAGE_SIDE))
    }

    private fun reject(reason: String) = VerificationOutcome.Decided(ProofVerdict.REJECTED, reason, aiVerified = false)

    companion object {
        /** The task as the user wrote it: title, plus the description when there is one. */
        fun taskText(task: TaskEntity): String =
            if (task.description.isBlank()) task.title.trim() else "${task.title.trim()} (${task.description.trim()})"
    }
}
