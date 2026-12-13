package com.studylock.app.di

import android.content.Context
import com.studylock.app.BuildConfig
import com.studylock.app.apps.InstalledAppsProvider
import com.studylock.app.blocking.BlockingController
import com.studylock.app.blocking.LockStateHolder
import com.studylock.app.data.db.StudyLockDatabase
import com.studylock.app.data.files.FileStore
import com.studylock.app.data.repo.BlockedAppRepository
import com.studylock.app.data.repo.SettingsRepository
import com.studylock.app.data.repo.TaskRepository
import com.studylock.app.verification.ClaudeVisionChecker
import com.studylock.app.verification.DisabledVisionChecker
import com.studylock.app.verification.HomeworkVisionChecker
import com.studylock.app.verification.ProofSubmitter
import com.studylock.app.verification.ProofVerifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual dependency injection: one instance of each long-lived object for the whole process. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val database = StudyLockDatabase.build(appContext)
    val fileStore = FileStore(appContext)
    val settingsRepository = SettingsRepository(appContext)
    val taskRepository = TaskRepository(database, fileStore)
    val blockedAppRepository = BlockedAppRepository(database)
    val installedApps = InstalledAppsProvider(appContext)

    val lockState = LockStateHolder(appContext, taskRepository, blockedAppRepository, appScope)
    val blockingController = BlockingController(appContext, lockState, appScope)

    val visionChecker: HomeworkVisionChecker =
        if (BuildConfig.ANTHROPIC_API_KEY.isNotBlank() || BuildConfig.ANTHROPIC_BASE_URL.isNotBlank()) {
            ClaudeVisionChecker(
                apiKey = BuildConfig.ANTHROPIC_API_KEY.ifBlank { "proxy-handles-auth" },
                baseUrl = BuildConfig.ANTHROPIC_BASE_URL,
            )
        } else {
            DisabledVisionChecker
        }

    private val verifier = ProofVerifier(visionChecker) { settingsRepository.settings.value }
    val proofSubmitter = ProofSubmitter(taskRepository, fileStore, verifier, appScope)

    fun start() {
        appScope.launch { taskRepository.recoverInterruptedVerifications() }
    }
}
