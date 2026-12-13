package com.studylock.app.verification

/** Optional AI check: does this image show completed homework for this task? */
interface HomeworkVisionChecker {
    val isAvailable: Boolean
    suspend fun check(jpeg: ByteArray, taskTitle: String, taskDescription: String): VisionResult
}

sealed interface VisionResult {
    data class Verdict(
        val showsCompletedWork: Boolean,
        val confidence: Double,
        val reason: String,
    ) : VisionResult

    /** The check could not run (offline, server error, refusal). Not a judgement on the proof. */
    data class Unavailable(val reason: String) : VisionResult
}

object DisabledVisionChecker : HomeworkVisionChecker {
    override val isAvailable = false
    override suspend fun check(jpeg: ByteArray, taskTitle: String, taskDescription: String) =
        VisionResult.Unavailable("AI check is not configured")
}
