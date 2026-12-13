package com.studylock.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {

    @Transaction
    @Query("SELECT * FROM tasks WHERE archived = 0 ORDER BY status = 'COMPLETED', createdAt DESC")
    fun observeActiveTasks(): Flow<List<TaskWithDetails>>

    @Transaction
    @Query("SELECT * FROM tasks WHERE id = :id")
    fun observeTask(id: Long): Flow<TaskWithDetails?>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getTask(id: Long): TaskEntity?

    /**
     * Number of active tasks that still keep the lock on.
     *
     * A task only stops counting when it is COMPLETED *and* has an accepted proof row,
     * so a status flipped by a bug (or a hand-edited database) can never unlock on its own.
     */
    @Query(
        """
        SELECT COUNT(*) FROM tasks t
        WHERE t.archived = 0 AND NOT (
            t.status = 'COMPLETED' AND EXISTS (
                SELECT 1 FROM proofs p WHERE p.taskId = t.id AND p.verdict = 'ACCEPTED'
            )
        )
        """
    )
    fun observeOutstandingCount(): Flow<Int>

    @Insert
    suspend fun insertTask(task: TaskEntity): Long

    @Insert
    suspend fun insertReferences(refs: List<ReferenceEntity>)

    @Insert
    suspend fun insertProof(proof: ProofEntity): Long

    @Query("UPDATE tasks SET status = :status, statusMessage = :message, completedAt = :completedAt WHERE id = :id")
    suspend fun updateStatus(id: Long, status: TaskStatus, message: String?, completedAt: Long?)

    @Query("UPDATE tasks SET status = 'PENDING', statusMessage = 'Verification was interrupted. Please submit your proof again.' WHERE status = 'VERIFYING'")
    suspend fun resetInterruptedVerifications()

    @Query("SELECT COUNT(*) FROM proofs WHERE taskId = :taskId AND verdict = 'ACCEPTED'")
    suspend fun acceptedProofCount(taskId: Long): Int

    /** Ends the session: completed tasks leave the active list. Pending tasks are never archived. */
    @Query(
        """
        UPDATE tasks SET archived = 1
        WHERE archived = 0 AND status = 'COMPLETED'
          AND EXISTS (SELECT 1 FROM proofs p WHERE p.taskId = tasks.id AND p.verdict = 'ACCEPTED')
        """
    )
    suspend fun archiveCompleted(): Int

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteTask(id: Long)

    @Query("SELECT filePath FROM task_references WHERE taskId = :taskId AND filePath IS NOT NULL UNION SELECT filePath FROM proofs WHERE taskId = :taskId")
    suspend fun filesOfTask(taskId: Long): List<String>
}

@Dao
interface BlockedAppDao {
    @Query("SELECT * FROM blocked_apps ORDER BY label COLLATE NOCASE")
    fun observeAll(): Flow<List<BlockedAppEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(app: BlockedAppEntity)

    @Query("DELETE FROM blocked_apps WHERE packageName = :packageName")
    suspend fun delete(packageName: String)
}
