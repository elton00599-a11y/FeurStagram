package com.studylock.app.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/** Lifecycle of a homework task. Only [COMPLETED] counts towards unlocking. */
enum class TaskStatus {
    /** Waiting for proof. */
    PENDING,

    /** Proof submitted, checks running. Reset to [PENDING] on app start if the process died mid-check. */
    VERIFYING,

    /** Last proof was rejected; the user must submit new proof. */
    REJECTED,

    /** Proof accepted. */
    COMPLETED,
}

/** PHOTO = in-app camera, GALLERY_IMAGE = picked from the gallery (e.g. a screenshot of online work). */
enum class ProofType { PHOTO, DOCUMENT, VOICE_NOTE, GALLERY_IMAGE }

enum class ProofVerdict { ACCEPTED, REJECTED }

enum class ReferenceType { PDF, IMAGE, TEXT_NOTE }

@Entity(tableName = "tasks", indices = [Index("archived")])
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String,
    val status: TaskStatus = TaskStatus.PENDING,
    /** Why the last proof was rejected, shown to the user. */
    val statusMessage: String? = null,
    val createdAt: Long,
    val completedAt: Long? = null,
    /** Archived tasks belong to a finished session and no longer affect the lock. */
    val archived: Boolean = false,
)

@Entity(
    tableName = "task_references",
    foreignKeys = [ForeignKey(
        entity = TaskEntity::class,
        parentColumns = ["id"],
        childColumns = ["taskId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("taskId")],
)
data class ReferenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val type: ReferenceType,
    /** Display name for files, or a short title for notes. */
    val label: String,
    /** Path inside app-private storage for files; null for notes. */
    val filePath: String? = null,
    /** Body of a text note. */
    val text: String? = null,
    val mimeType: String? = null,
)

@Entity(
    tableName = "proofs",
    foreignKeys = [ForeignKey(
        entity = TaskEntity::class,
        parentColumns = ["id"],
        childColumns = ["taskId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("taskId")],
)
data class ProofEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val type: ProofType,
    /** Copy of the proof inside app-private storage, so deleting the original changes nothing. */
    val filePath: String,
    val mimeType: String,
    val verdict: ProofVerdict,
    /** Human-readable summary of the checks that ran. */
    val verificationNote: String,
    /** True when the AI vision check ran and agreed. */
    val aiVerified: Boolean,
    val submittedAt: Long,
)

/** An app the user chose to block while homework is pending. */
@Entity(tableName = "blocked_apps")
data class BlockedAppEntity(
    @PrimaryKey val packageName: String,
    val label: String,
)

data class TaskWithDetails(
    @Embedded val task: TaskEntity,
    @Relation(parentColumn = "id", entityColumn = "taskId")
    val references: List<ReferenceEntity>,
    @Relation(parentColumn = "id", entityColumn = "taskId")
    val proofs: List<ProofEntity>,
) {
    val acceptedProof: ProofEntity?
        get() = proofs.filter { it.verdict == ProofVerdict.ACCEPTED }.maxByOrNull { it.submittedAt }
    val latestProof: ProofEntity?
        get() = proofs.maxByOrNull { it.submittedAt }
}
