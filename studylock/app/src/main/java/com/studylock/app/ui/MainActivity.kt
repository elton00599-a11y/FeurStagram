package com.studylock.app.ui

import android.os.Bundle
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

    override fun onResume() {
        super.onResume()
        // Coming to the foreground is an allowed moment to (re)start the monitor service.
        (application as StudyLockApp).container.blockingController.ensureState()
    }
}
