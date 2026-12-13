package com.studylock.app.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.studylock.app.blocking.LockSnapshot
import com.studylock.app.data.db.TaskStatus
import com.studylock.app.data.db.TaskWithDetails
import com.studylock.app.ui.common.containerFactory
import com.studylock.app.ui.common.rememberContainer
import com.studylock.app.ui.task.StatusChip
import com.studylock.app.ui.theme.LockedRed
import com.studylock.app.ui.theme.UnlockedGreen
import androidx.compose.ui.platform.LocalContext
import android.app.Application

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onAddTask: () -> Unit,
    onOpenTask: (Long) -> Unit,
    onOpenApps: () -> Unit,
    onOpenSetup: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as Application
    val vm: HomeViewModel = viewModel(factory = containerFactory { HomeViewModel(app, it.taskRepository, it.lockState) })
    val tasks by vm.tasksList.collectAsStateWithLifecycle()
    val lock by vm.lock.collectAsStateWithLifecycle()
    val ready by vm.blockingReady.collectAsStateWithLifecycle()
    val hasKey by rememberContainer().apiKeyStore.hasKey.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) { vm.refreshPermissions(); onPauseOrDispose { } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("StudyLock") },
                actions = {
                    IconButton(onClick = onOpenApps) { Icon(Icons.Filled.Apps, "Blocked apps") }
                    IconButton(onClick = onOpenSetup) { Icon(Icons.Filled.Settings, "Setup") }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddTask,
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Add task") },
            )
        },
    ) { padding ->
        val list = tasks
        if (list == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { LockStatusCard(lock, list) }
            if (!ready) item { SetupWarning(onOpenSetup) }
            if (!hasKey) {
                item {
                    InfoCard(
                        "Gemini API anahtarı eksik",
                        "Kanıt fotoğrafları Gemini ile kontrol edilir. Anahtarı Ayarlar'a ekleyene kadar kilit açılamaz.",
                        "Anahtarı ekle", onOpenSetup,
                    )
                }
            }
            if (lock.blockedPackages.isEmpty()) {
                item {
                    InfoCard("No apps selected", "Choose which apps to block while homework is pending.", "Choose apps", onOpenApps)
                }
            }
            val allDone = list.isNotEmpty() && list.all { it.task.status == TaskStatus.COMPLETED && it.acceptedProof != null }
            if (allDone) {
                item {
                    InfoCard(
                        "All done!", "Every task has accepted proof, so your apps are unlocked. " +
                            "Finish the session to clear the list.", "Finish session", vm::finishSession,
                    )
                }
            }
            if (list.isEmpty()) {
                item {
                    Text(
                        "No homework yet. Add a task to start a study session: your selected apps lock until every task has proof.",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                    )
                }
            }
            items(list, key = { it.task.id }) { TaskRow(it, onClick = { onOpenTask(it.task.id) }) }
        }
    }
}

@Composable
private fun LockStatusCard(lock: LockSnapshot, tasks: List<TaskWithDetails>) {
    val locked = lock.isLocked
    val color = if (locked) LockedRed else UnlockedGreen
    Card(colors = CardDefaults.cardColors(containerColor = color, contentColor = Color.White)) {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (locked) Icons.Filled.Lock else Icons.Filled.LockOpen, null, Modifier.size(40.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                Text(if (locked) "Apps locked" else "Apps unlocked", style = MaterialTheme.typography.titleLarge)
                val done = tasks.count { it.task.status == TaskStatus.COMPLETED }
                Text(
                    when {
                        tasks.isEmpty() -> "Add homework to start a session"
                        locked -> "$done of ${tasks.size} tasks done · ${lock.blockedPackages.size} apps blocked"
                        lock.outstandingTasks > 0 -> "${lock.outstandingTasks} tasks pending, but no apps are selected"
                        else -> "All ${tasks.size} tasks completed with proof"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun SetupWarning(onOpenSetup: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, null)
            Spacer(Modifier.width(12.dp))
            Text("Erişilebilirlik hizmeti kapalı. Açık olmazsa kilit atlatılabilir.", Modifier.weight(1f))
            Button(onClick = onOpenSetup) { Text("Aç") }
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String, action: String, onAction: () -> Unit) {
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.size(8.dp))
            OutlinedButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun TaskRow(item: TaskWithDetails, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.task.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                StatusChip(item.task.status)
            }
            if (item.task.description.isNotBlank()) {
                Text(item.task.description, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
            }
            item.task.statusMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
