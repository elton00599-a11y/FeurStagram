package com.studylock.app.verification

/** AI check: does this photo prove the task was really done? */
interface HomeworkVisionChecker {
    /** [taskText] is the task as the user wrote it; [jpeg] is already downscaled. */
    suspend fun check(jpeg: ByteArray, taskText: String): VisionResult
}

sealed interface VisionResult {
    /** The model answered. [approved] is true only for the exact answer "EVET". */
    data class Answered(val approved: Boolean, val rawAnswer: String) : VisionResult

    /** The check could not run. The lock stays on and [reason] is shown to the user. */
    data class Failed(val reason: String) : VisionResult
}
