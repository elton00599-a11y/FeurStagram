package com.studylock.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [TaskEntity::class, ReferenceEntity::class, ProofEntity::class, BlockedAppEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class StudyLockDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun blockedAppDao(): BlockedAppDao

    companion object {
        fun build(context: Context): StudyLockDatabase =
            Room.databaseBuilder(context, StudyLockDatabase::class.java, "studylock.db")
                // Add Migration objects here when the schema changes; never fall back to a destructive
                // migration, since that would silently wipe pending tasks and unlock the apps.
                .build()
    }
}
