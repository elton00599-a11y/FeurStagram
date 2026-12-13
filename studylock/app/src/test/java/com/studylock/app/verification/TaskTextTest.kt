package com.studylock.app.verification

import com.studylock.app.data.db.TaskEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class TaskTextTest {
    @Test fun usesTitleAndDescriptionFromTheTask() {
        assertEquals("Matematik s.42", ProofVerifier.taskText(TaskEntity(title = " Matematik s.42 ", description = "", createdAt = 0)))
        assertEquals(
            "Matematik s.42 (1-10 arası alıştırmalar)",
            ProofVerifier.taskText(TaskEntity(title = "Matematik s.42", description = "1-10 arası alıştırmalar", createdAt = 0)),
        )
    }
}
