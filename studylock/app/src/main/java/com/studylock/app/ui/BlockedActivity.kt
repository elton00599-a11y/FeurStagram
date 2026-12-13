package com.studylock.app.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studylock.app.StudyLockApp
import com.studylock.app.ui.theme.LockedRed
import com.studylock.app.ui.theme.StudyLockTheme

/**
 * Full-screen interstitial shown when a blocked app is opened. It lives in its own task with
 * noHistory, and "back" goes to the home screen, so there is no path back into the blocked app.
 */
class BlockedActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as StudyLockApp).container
        val blockedPackage = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        val appLabel = container.installedApps.labelFor(blockedPackage)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })

        setContent {
            StudyLockTheme {
                val snapshot by container.lockState.snapshot.collectAsStateWithLifecycle()
                // Proof accepted while this screen is up: nothing left to block.
                LaunchedEffect(snapshot.isLocked) { if (!snapshot.isLocked) finish() }
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Filled.Lock, null, tint = LockedRed, modifier = Modifier.size(72.dp))
                        Spacer(Modifier.height(24.dp))
                        Text("$appLabel is locked", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(12.dp))
                        val n = snapshot.outstandingTasks
                        Text(
                            "Finish your homework first. " +
                                (if (n == 1) "1 task still needs proof." else "$n tasks still need proof."),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Spacer(Modifier.height(32.dp))
                        Button(onClick = ::openTasks, modifier = Modifier.fillMaxWidth()) { Text("Go to my tasks") }
                        TextButton(onClick = ::goHome) { Text("Close") }
                    }
                }
            }
        }
    }

    private fun openTasks() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        const val EXTRA_PACKAGE = "blocked_package"
    }
}
