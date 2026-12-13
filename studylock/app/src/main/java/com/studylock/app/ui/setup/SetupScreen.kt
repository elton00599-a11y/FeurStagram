package com.studylock.app.ui.setup

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.studylock.app.data.repo.ApiKeyStore
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studylock.app.blocking.AppBlockerAccessibilityService
import com.studylock.app.blocking.PermissionChecker
import com.studylock.app.ui.common.rememberContainer
import com.studylock.app.ui.theme.UnlockedGreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = rememberContainer()
    // Bumped on resume so every status below is re-read after returning from system Settings.
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Setup & permissions") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        )
    }) { padding ->
        @Suppress("UNUSED_EXPRESSION") tick
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Blocking", style = MaterialTheme.typography.titleMedium)
            PermissionRow(
                "1. Erişilebilirlik hizmeti (zorunlu)",
                "Engelli bir uygulama açılınca anında algılar. StudyLock kapatılsa bile sistem bu hizmeti yeniden başlatır.",
                AppBlockerAccessibilityService.isEnabled(context),
            ) { context.launch(PermissionChecker.accessibilitySettingsIntent()) }
            PermissionRow(
                "2. Usage access (backup)",
                "Lets StudyLock see the foreground app if the accessibility service gets turned off.",
                PermissionChecker.hasUsageAccess(context),
            ) { context.launch(PermissionChecker.usageAccessIntent(context)) }
            PermissionRow(
                "3. Display over other apps",
                "Needed by the backup monitor to bring the block screen to the front.",
                PermissionChecker.canDrawOverlays(context),
            ) { context.launch(PermissionChecker.overlayIntent(context)) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PermissionRow(
                    "4. Notifications",
                    "Shows how many tasks are left while apps are locked.",
                    PermissionChecker.hasNotificationPermission(context),
                ) { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
            PermissionRow(
                "5. Unrestricted battery",
                "Stops the system from killing the lock to save battery.",
                PermissionChecker.isIgnoringBatteryOptimizations(context),
            ) { context.launch(PermissionChecker.batteryOptimizationIntent(context)) }

            HorizontalDivider()
            Text("Fotoğraf kontrolü (Gemini)", style = MaterialTheme.typography.titleMedium)
            GeminiKeyCard(container.apiKeyStore)
        }
    }
}

private fun Context.launch(intent: Intent) {
    runCatching { startActivity(intent) }
}

@Composable
private fun PermissionRow(title: String, body: String, granted: Boolean, onGrant: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (granted) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
                tint = if (granted) UnlockedGreen else MaterialTheme.colorScheme.outline,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(body, style = MaterialTheme.typography.bodySmall)
            }
            if (!granted) OutlinedButton(onClick = onGrant) { Text("Grant") }
        }
    }
}

@Composable
private fun GeminiKeyCard(store: ApiKeyStore) {
    val hasKey by store.hasKey.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hasKey && !editing) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = UnlockedGreen)
                    Spacer(Modifier.width(12.dp))
                    Text("Gemini API anahtarı kayıtlı (…${store.hint().orEmpty()})", Modifier.weight(1f))
                }
                Text(
                    "Anahtar telefonda şifreli olarak saklanır. Kanıt fotoğrafları yalnızca Gemini EVET derse kabul edilir.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = { editing = true }) { Text("Anahtarı değiştir") }
            } else {
                Text(
                    "aistudio.google.com → Get API key → Create API key. Oluşan anahtarı kopyalayıp buraya yapıştırın. " +
                        "Anahtar olmadan fotoğraflar kontrol edilemez ve kilit açılmaz.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = input, onValueChange = { input = it.trim() },
                    label = { Text("Gemini API anahtarı") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { store.save(input); input = ""; editing = false },
                        enabled = input.length >= 20,
                    ) { Text("Kaydet") }
                    if (hasKey) OutlinedButton(onClick = { input = ""; editing = false }) { Text("Vazgeç") }
                }
            }
        }
    }
}
