package com.studylock.app.ui

import android.app.ActivityManager
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.studylock.app.StudyLockApp
import com.studylock.app.ui.apps.BlockedAppsScreen
import com.studylock.app.ui.home.HomeScreen
import com.studylock.app.ui.proof.CameraCaptureScreen
import com.studylock.app.ui.setup.SetupScreen
import com.studylock.app.ui.task.AddTaskScreen
import com.studylock.app.ui.task.TaskDetailScreen
import com.studylock.app.ui.theme.StudyLockTheme

object Routes {
    const val HOME = "home"
    const val ADD_TASK = "task/new"
    const val TASK = "task/{taskId}"
    const val CAMERA = "task/{taskId}/camera"
    const val APPS = "apps"
    const val SETUP = "setup"
    fun task(id: Long) = "task/$id"
    fun camera(id: Long) = "task/$id/camera"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val lockState = (application as StudyLockApp).container.lockState
        lifecycleScope.launch {
            lockState.snapshot.map { it.isLocked }.distinctUntilChanged().collect(::syncRecentsVisibility)
        }
        setContent {
            StudyLockTheme {
                val nav = rememberNavController()
                val idArg = listOf(navArgument("taskId") { type = NavType.LongType })
                NavHost(nav, startDestination = Routes.HOME) {
                    composable(Routes.HOME) {
                        HomeScreen(
                            onAddTask = { nav.navigate(Routes.ADD_TASK) },
                            onOpenTask = { nav.navigate(Routes.task(it)) },
                            onOpenApps = { nav.navigate(Routes.APPS) },
                            onOpenSetup = { nav.navigate(Routes.SETUP) },
                        )
                    }
                    composable(Routes.ADD_TASK) {
                        AddTaskScreen(onDone = { nav.popBackStack() })
                    }
                    composable(Routes.TASK, arguments = idArg) { entry ->
                        val id = entry.arguments!!.getLong("taskId")
                        TaskDetailScreen(
                            taskId = id,
                            onBack = { nav.popBackStack() },
                            onTakePhoto = { nav.navigate(Routes.camera(id)) },
                        )
                    }
                    composable(Routes.CAMERA, arguments = idArg) { entry ->
                        CameraCaptureScreen(
                            taskId = entry.arguments!!.getLong("taskId"),
                            onDone = { nav.popBackStack() },
                        )
                    }
                    composable(Routes.APPS) { BlockedAppsScreen(onBack = { nav.popBackStack() }) }
                    composable(Routes.SETUP) { SetupScreen(onBack = { nav.popBackStack() }) }
                }
            }
        }
    }

    /**
     * While apps are locked, StudyLock is hidden from Recents, so it can't be swiped away there
     * (swiping kills the process and was a way around the lock). It is still opened from the launcher.
     */
    private fun syncRecentsVisibility(locked: Boolean) {
        getSystemService(ActivityManager::class.java).appTasks.forEach { task ->
            runCatching { task.setExcludeFromRecents(locked) }
        }
    }

    override fun onResume() {
        super.onResume()
        // Coming to the foreground is an allowed moment to (re)start the monitor service.
        (application as StudyLockApp).container.blockingController.ensureState()
    }
}
