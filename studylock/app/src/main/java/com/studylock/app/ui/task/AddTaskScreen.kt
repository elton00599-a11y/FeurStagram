package com.studylock.app.ui.task

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.studylock.app.data.repo.DraftReference
import com.studylock.app.ui.common.containerFactory

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTaskScreen(onDone: () -> Unit) {
    val vm: AddTaskViewModel = viewModel(factory = containerFactory { AddTaskViewModel(it.taskRepository) })
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showNoteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.saved) { if (state.saved) onDone() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        uris.forEach { uri ->
            val resolver = context.contentResolver
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "File"
            vm.addFile(uri, resolver.getType(uri), name)
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("New homework task") },
            navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = state.title, onValueChange = vm::setTitle, label = { Text("Title") },
                placeholder = { Text("Maths worksheet p. 42") }, singleLine = true,
                isError = state.error != null && state.title.isBlank(), modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.description, onValueChange = vm::setDescription, label = { Text("Description") },
                placeholder = { Text("Exercises 1–12, show your working") }, minLines = 3, modifier = Modifier.fillMaxWidth(),
            )

            Text("Reference material (optional)", style = MaterialTheme.typography.titleSmall)
            state.references.forEachIndexed { i, r ->
                ListItem(
                    headlineContent = { Text(r.label) },
                    leadingContent = {
                        Icon(
                            when (val ref = r.ref) {
                                is DraftReference.Note -> Icons.AutoMirrored.Filled.Notes
                                is DraftReference.FileRef ->
                                    if (ref.type.name == "PDF") Icons.Filled.PictureAsPdf else Icons.Filled.Image
                            }, null,
                        )
                    },
                    trailingContent = { IconButton(onClick = { vm.removeReference(i) }) { Icon(Icons.Filled.Close, "Remove") } },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker.launch(arrayOf("application/pdf", "image/*")) }) {
                    Icon(Icons.Filled.AttachFile, null); Text(" PDF / image")
                }
                OutlinedButton(onClick = { showNoteDialog = true }) {
                    Icon(Icons.AutoMirrored.Filled.Notes, null); Text(" Text note")
                }
            }

            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Text(
                "Adding a task locks your selected apps until you submit proof that it's done.",
                style = MaterialTheme.typography.bodySmall,
            )
            Button(onClick = vm::save, enabled = !state.saving, modifier = Modifier.fillMaxWidth()) {
                Text(if (state.saving) "Saving…" else "Save task")
            }
        }
    }

    if (showNoteDialog) NoteDialog(onDismiss = { showNoteDialog = false }) { t, b -> vm.addNote(t, b); showNoteDialog = false }
}

@Composable
private fun NoteDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Text note") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true)
                OutlinedTextField(body, { body = it }, label = { Text("Note") }, minLines = 4)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(title, body) }, enabled = body.isNotBlank()) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
