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

    /**
     * @param imageTakenAt for gallery images: when the image was taken/created (epoch ms), or null if unknown.
     */
    suspend fun verify(task: TaskEntity, type: ProofType, file: File, imageTakenAt: Long? = null, now: Long = System.currentTimeMillis()): VerificationOutcome {
        val source = when (type) {
            ProofType.PHOTO -> ImageSource.CAMERA
            ProofType.GALLERY_IMAGE -> ImageSource.GALLERY
            else -> return VerificationOutcome.Inconclusive("Sadece fotoğraf ya da galeriden görsel kanıt olarak kabul edilir.")
        }
        if (source == ImageSource.GALLERY) {
            galleryDateProblem(task, imageTakenAt, now)?.let { return reject(it) }
        }
        val prepared = withContext(Dispatchers.Default) { prepare(file, allowDark = source == ImageSource.GALLERY) }
        return when (prepared) {
            is Prepared.Rejected -> reject(prepared.reason)
            is Prepared.Image -> when (val r = vision.check(prepared.jpeg, taskText(task), source)) {
                is VisionResult.Answered ->
                    if (r.approved) VerificationOutcome.Decided(ProofVerdict.ACCEPTED, "Gemini: EVET", aiVerified = true)
                    else reject("Gemini bu görseli kabul etmedi (cevap: ${r.rawAnswer.take(40)}). Görevin yapıldığını açıkça gösteren bir görsel gönderin.")
                is VisionResult.Failed -> VerificationOutcome.Inconclusive(r.reason)
            }
        }
    }

    private sealed interface Prepared {
        class Image(val jpeg: ByteArray) : Prepared
        class Rejected(val reason: String) : Prepared
    }

    private fun prepare(file: File, allowDark: Boolean): Prepared {
        val bitmap = MediaInspector.decodeSampled(file, maxSide = GeminiVisionChecker.MAX_IMAGE_SIDE * 2)
            ?: return Prepared.Rejected("Görsel okunamadı. Lütfen başka bir görsel deneyin.")
        // Cheap pre-filter: a black or blank picture is rejected without spending free quota.
        // It can only reject, never accept.
        val heuristic = ImageHeuristics.evaluate(MediaInspector.heuristics(bitmap), allowDark)
        if (heuristic is ImageHeuristics.Result.Rejected) return Prepared.Rejected(heuristic.reason)
        // Downscale so the longest side is at most 1024 px before sending.
        return Prepared.Image(MediaInspector.toJpeg(bitmap, maxSide = GeminiVisionChecker.MAX_IMAGE_SIDE))
    }

    private fun reject(reason: String) = VerificationOutcome.Decided(ProofVerdict.REJECTED, reason, aiVerified = false)

    companion object {
        /** A gallery image may be up to this much older than the task (e.g. task added right after finishing). */
        const val GALLERY_GRACE_MS = 30 * 60 * 1000L

        /**
         * Old photos and images saved long ago can't be reused: a gallery image must have been
         * created after the task was added. Returns the rejection reason, or null if the date is fine.
         */
        fun galleryDateProblem(task: TaskEntity, takenAt: Long?, now: Long): String? = when {
            takenAt == null ->
                "Bu görselin ne zaman oluşturulduğu anlaşılamadı. Yeni bir ekran görüntüsü alın ya da kamerayla çekin."
            takenAt < task.createdAt - GALLERY_GRACE_MS ->
                "Bu görsel görev eklenmeden önce oluşturulmuş. Görevi bitirdikten sonra yeni bir ekran görüntüsü alın."
            takenAt > now + 10 * 60 * 1000L ->
                "Görselin tarihi ileri bir zamanı gösteriyor. Yeni bir ekran görüntüsü alın."
            else -> null
        }

        /** The task as the user wrote it: title, plus the description when there is one. */
        fun taskText(task: TaskEntity): String =
            if (task.description.isBlank()) task.title.trim() else "${task.title.trim()} (${task.description.trim()})"
    }
}
