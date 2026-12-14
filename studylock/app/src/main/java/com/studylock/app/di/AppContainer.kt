package com.studylock.app.di

import android.content.Context
import com.studylock.app.apps.InstalledAppsProvider
import com.studylock.app.blocking.BlockingController
import com.studylock.app.blocking.LockStateHolder
import com.studylock.app.data.db.StudyLockDatabase
import com.studylock.app.data.files.FileStore
import com.studylock.app.data.repo.BlockedAppRepository
import com.studylock.app.data.repo.ApiKeyStore
import com.studylock.app.data.repo.TaskRepository
import com.studylock.app.verification.GeminiVisionChecker
import com.studylock.app.verification.HomeworkVisionChecker
import com.studylock.app.verification.ProofSubmitter
import com.studylock.app.verification.ProofVerifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.glance.appwidget.updateAll
import com.studylock.app.widget.TasksWidget
import com.studylock.app.widget.WidgetState

/** Manual dependency injection: one instance of each long-lived object for the whole process. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val database = StudyLockDatabase.build(appContext)
    val fileStore = FileStore(appContext)
    val apiKeyStore = ApiKeyStore(appContext)
    val taskRepository = TaskRepository(database, fileStore)
    val blockedAppRepository = BlockedAppRepository(database)
    val installedApps = InstalledAppsProvider(appContext)

    val lockState = LockStateHolder(appContext, taskRepository, blockedAppRepository, appScope)
    val blockingController = BlockingController(appContext, lockState, appScope)

    val visionChecker: HomeworkVisionChecker = GeminiVisionChecker(apiKeyStore)

    private val verifier = ProofVerifier(visionChecker)
    val proofSubmitter = ProofSubmitter(taskRepository, fileStore, verifier, appScope)

    fun start() {
        appScope.launch { taskRepository.recoverInterruptedVerifications() }
        // Keep the home-screen widget in sync with tasks and lock state while the process is alive.
        appScope.launch {
            combine(taskRepository.observeActiveTasks(), lockState.snapshot, WidgetState::from)
                .distinctUntilChanged()
                .collectLatest {
                    delay(300) // coalesce bursts (e.g. VERIFYING → COMPLETED)
                    runCatching { TasksWidget().updateAll(appContext) }
                }
        }
    }
}
