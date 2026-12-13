package com.studylock.app.data.repo

import com.studylock.app.data.db.BlockedAppEntity
import com.studylock.app.data.db.StudyLockDatabase
import kotlinx.coroutines.flow.Flow

class BlockedAppRepository(db: StudyLockDatabase) {
    private val dao = db.blockedAppDao()

    fun observeBlockedApps(): Flow<List<BlockedAppEntity>> = dao.observeAll()

    suspend fun setBlocked(packageName: String, label: String, blocked: Boolean) {
        if (blocked) dao.upsert(BlockedAppEntity(packageName, label)) else dao.delete(packageName)
    }
}
