package com.studylock.app.ui.apps

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.clickable
import com.studylock.app.ui.common.containerFactory

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockedAppsScreen(onBack: () -> Unit) {
    val vm: BlockedAppsViewModel = viewModel(
        factory = containerFactory { BlockedAppsViewModel(it.installedApps, it.blockedAppRepository, it.lockState) }
    )
    val state by vm.state.collectAsStateWithLifecycle()

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Apps to block") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = { TextButton(onClick = vm::blockSuggested) { Text("Select suggested") } },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = state.query, onValueChange = vm::setQuery,
                leadingIcon = { Icon(Icons.Filled.Search, null) }, placeholder = { Text("Search apps") },
                singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (state.locked) {
                Text(
                    "Apps are locked right now. You can add apps, but removing them is only possible once all tasks are done.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            if (state.loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                LazyColumn {
                    items(state.rows, key = { it.app.packageName }) { row ->
                        val enabled = !(row.blocked && state.locked)
                        ListItem(
                            headlineContent = { Text(row.app.label) },
                            supportingContent = if (row.app.suggested) ({ Text("Suggested") }) else null,
                            leadingContent = {
                                row.app.icon?.let { Image(it.asImageBitmap(), null, Modifier.size(40.dp)) }
                            },
                            trailingContent = { Checkbox(checked = row.blocked, onCheckedChange = { vm.toggle(row) }, enabled = enabled) },
                            modifier = Modifier.clickable(enabled = enabled) { vm.toggle(row) },
                        )
                    }
                }
            }
        }
    }
}
