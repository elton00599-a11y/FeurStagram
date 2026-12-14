package com.studylock.app.verification

import com.studylock.app.data.db.TaskEntity
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GalleryDateTest {
    private val hour = 60 * 60 * 1000L
    private val created = 1_000 * hour
    private val now = created + 3 * hour
    private val task = TaskEntity(title = "Online test", description = "", createdAt = created)

    @Test fun imageAfterTaskIsAccepted() = assertNull(ProofVerifier.galleryDateProblem(task, created + hour, now))

    @Test fun imageShortlyBeforeTaskIsWithinGrace() =
        assertNull(ProofVerifier.galleryDateProblem(task, created - 10 * 60 * 1000L, now))

    @Test fun oldImageIsRejected() = assertNotNull(ProofVerifier.galleryDateProblem(task, created - 24 * hour, now))

    @Test fun unknownDateIsRejected() = assertNotNull(ProofVerifier.galleryDateProblem(task, null, now))

    @Test fun futureDateIsRejected() = assertNotNull(ProofVerifier.galleryDateProblem(task, now + 2 * hour, now))
}
