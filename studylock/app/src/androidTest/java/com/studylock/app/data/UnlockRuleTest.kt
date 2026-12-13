package com.studylock.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studylock.app.data.db.ProofEntity
import com.studylock.app.data.db.ProofType
import com.studylock.app.data.db.ProofVerdict
import com.studylock.app.data.db.StudyLockDatabase
import com.studylock.app.data.db.TaskEntity
import com.studylock.app.data.db.TaskStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The lock lifts only when every active task is COMPLETED *and* has an accepted proof row. */
@RunWith(AndroidJUnit4::class)
class UnlockRuleTest {
    private lateinit var db: StudyLockDatabase

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), StudyLockDatabase::class.java).build()
    }

    @After fun tearDown() = db.close()

    private fun proof(taskId: Long, verdict: ProofVerdict) = ProofEntity(
        taskId = taskId, type = ProofType.PHOTO, filePath = "/x.jpg", mimeType = "image/jpeg",
        verdict = verdict, verificationNote = "", aiVerified = false, submittedAt = 1,
    )

    @Test fun outstandingCountFollowsProofs() = runTest {
        val dao = db.taskDao()
        val a = dao.insertTask(TaskEntity(title = "A", description = "", createdAt = 0))
        val b = dao.insertTask(TaskEntity(title = "B", description = "", createdAt = 0))
        assertEquals(2, dao.observeOutstandingCount().first())

        // A status change without a proof does not count.
        dao.updateStatus(a, TaskStatus.COMPLETED, null, 1)
        assertEquals(2, dao.observeOutstandingCount().first())

        // A rejected proof does not count either.
        dao.insertProof(proof(a, ProofVerdict.REJECTED))
        assertEquals(2, dao.observeOutstandingCount().first())

        dao.insertProof(proof(a, ProofVerdict.ACCEPTED))
        assertEquals(1, dao.observeOutstandingCount().first())

        dao.insertProof(proof(b, ProofVerdict.ACCEPTED))
        dao.updateStatus(b, TaskStatus.COMPLETED, null, 1)
        assertEquals(0, dao.observeOutstandingCount().first())

        // Finishing the session archives both; a new task locks again.
        assertEquals(2, dao.archiveCompleted())
        dao.insertTask(TaskEntity(title = "C", description = "", createdAt = 0))
        assertEquals(1, dao.observeOutstandingCount().first())
    }
}
