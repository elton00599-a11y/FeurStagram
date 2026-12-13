package com.studylock.app.ui.task

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.studylock.app.data.db.ProofEntity
import com.studylock.app.data.db.ProofType
import com.studylock.app.data.db.ProofVerdict
import com.studylock.app.data.db.ReferenceEntity
import com.studylock.app.data.db.ReferenceType
import com.studylock.app.data.db.TaskStatus
import com.studylock.app.ui.common.LocalImage
import com.studylock.app.ui.common.containerFactory
import com.studylock.app.ui.common.openFile
import com.studylock.app.ui.proof.VoiceRecorderDialog
import com.studylock.app.ui.theme.LockedRed
import com.studylock.app.ui.theme.UnlockedGreen
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskDetailScreen(taskId: Long, onBack: () -> Unit, onTakePhoto: () -> Unit) {
    val vm: TaskDetailViewModel = viewModel(
        key = "task-$taskId",
        factory = containerFactory { TaskDetailViewModel(taskId, it.taskRepository, it.proofSubmitter, it.fileStore) },
    )
    val item by vm.task.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showRecorder by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::submitDocument)
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) onTakePhoto()
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) showRecorder = true
    }
    fun withPermission(permission: String, launcher: () -> Unit, request: (String) -> Unit) {
        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) launcher()
        else request(permission)
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(item?.task?.title ?: "Task") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = {
                val t = item
                if (t != null && vm.canDelete(t)) {
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete") }
                }
            },
        )
    }) { padding ->
        val t = item ?: return@Scaffold
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusChip(t.task.status)
                Spacer(Modifier.width(8.dp))
                Text(
                    "Added " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(t.task.createdAt)),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (t.task.description.isNotBlank()) Text(t.task.description, style = MaterialTheme.typography.bodyLarge)

            if (t.references.isNotEmpty()) {
                Text("Reference material", style = MaterialTheme.typography.titleMedium)
                t.references.forEach { ReferenceRow(it) }
                HorizontalDivider()
            }

            Text("Proof of completion", style = MaterialTheme.typography.titleMedium)
            when (t.task.status) {
                TaskStatus.COMPLETED -> t.acceptedProof?.let { ProofCard(it) }
                TaskStatus.VERIFYING -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp)); Spacer(Modifier.width(12.dp)); Text("Checking your proof…")
                }
                TaskStatus.PENDING, TaskStatus.REJECTED -> {
                    t.task.statusMessage?.let {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                            Text(it, Modifier.padding(12.dp))
                        }
                    }
                    Text(
                        "Show that this task is finished. The apps unlock once every task has accepted proof.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(
                        onClick = { withPermission(Manifest.permission.CAMERA, onTakePhoto) { cameraPermission.launch(it) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Icon(Icons.Filled.CameraAlt, null); Text("  Take a photo of my work") }
                    OutlinedButton(onClick = { pdfPicker.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.PictureAsPdf, null); Text("  Upload completed PDF")
                    }
                    OutlinedButton(
                        onClick = { withPermission(Manifest.permission.RECORD_AUDIO, { showRecorder = true }) { micPermission.launch(it) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Icon(Icons.Filled.Mic, null); Text("  Record a voice note") }
                    t.latestProof?.takeIf { it.verdict == ProofVerdict.REJECTED }?.let {
                        Text("Last attempt", style = MaterialTheme.typography.labelLarge)
                        ProofCard(it)
                    }
                }
            }
        }
    }

    if (showRecorder) {
        VoiceRecorderDialog(
            newFile = { vm.fileStore.newProofFile("m4a") },
            onDismiss = { showRecorder = false },
            onRecorded = { file -> showRecorder = false; vm.submitVoiceNote(file) },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete task?") },
            text = { Text("The task and its files will be removed.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete(onBack) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ReferenceRow(ref: ReferenceEntity) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(ref.label) },
        supportingContent = if (ref.type == ReferenceType.TEXT_NOTE && expanded) ({ Text(ref.text.orEmpty()) }) else null,
        leadingContent = {
            Icon(
                when (ref.type) {
                    ReferenceType.PDF -> Icons.Filled.PictureAsPdf
                    ReferenceType.IMAGE -> Icons.Filled.Image
                    ReferenceType.TEXT_NOTE -> Icons.AutoMirrored.Filled.Notes
                }, null,
            )
        },
        modifier = Modifier.clickable {
            if (ref.type == ReferenceType.TEXT_NOTE) expanded = !expanded
            else ref.filePath?.let { openFile(context, it, ref.mimeType) }
        },
    )
}

@Composable
private fun ProofCard(proof: ProofEntity) {
    val context = LocalContext.current
    val accepted = proof.verdict == ProofVerdict.ACCEPTED
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Verified, null, tint = if (accepted) UnlockedGreen else LockedRed)
                Spacer(Modifier.width(8.dp))
                Text(if (accepted) "Accepted" else "Rejected", style = MaterialTheme.typography.titleSmall)
                if (proof.aiVerified) { Spacer(Modifier.width(8.dp)); AssistChip(onClick = {}, label = { Text("AI verified") }) }
            }
            Text(proof.verificationNote, style = MaterialTheme.typography.bodySmall)
            when (proof.type) {
                ProofType.PHOTO -> LocalImage(proof.filePath, Modifier.fillMaxWidth().heightIn(max = 320.dp))
                ProofType.DOCUMENT -> OutlinedButton(onClick = { openFile(context, proof.filePath, proof.mimeType) }) { Text("Open PDF") }
                ProofType.VOICE_NOTE -> OutlinedButton(onClick = { openFile(context, proof.filePath, proof.mimeType) }) { Text("Play recording") }
            }
        }
    }
}

@Composable
fun StatusChip(status: TaskStatus) {
    val (label, color) = when (status) {
        TaskStatus.PENDING -> "Needs proof" to MaterialTheme.colorScheme.tertiary
        TaskStatus.VERIFYING -> "Checking…" to MaterialTheme.colorScheme.secondary
        TaskStatus.REJECTED -> "Rejected" to LockedRed
        TaskStatus.COMPLETED -> "Completed" to UnlockedGreen
    }
    AssistChip(onClick = {}, label = { Text(label, color = color) })
}
