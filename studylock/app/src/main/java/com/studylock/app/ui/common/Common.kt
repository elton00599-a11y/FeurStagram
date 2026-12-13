package com.studylock.app.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import com.studylock.app.StudyLockApp
import com.studylock.app.di.AppContainer
import com.studylock.app.verification.MediaInspector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Builds a ViewModel from the [AppContainer] without a DI framework. */
inline fun <reified VM : ViewModel> containerFactory(crossinline create: (AppContainer) -> VM) =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            val app = extras[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as StudyLockApp
            return create(app.container) as T
        }
    }

/** Shows an app-private image file, decoded off the main thread. */
@Composable
fun LocalImage(path: String, modifier: Modifier = Modifier) {
    val bitmap by produceState<Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { MediaInspector.decodeSampled(File(path), 1080) }
    }
    val bmp = bitmap
    if (bmp == null) {
        Box(modifier.fillMaxWidth().heightIn(min = 120.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else {
        Image(bmp.asImageBitmap(), contentDescription = null, modifier = modifier, contentScale = ContentScale.Fit)
    }
}

/** Opens an app-private file in another app (PDF viewer, gallery, audio player). */
fun openFile(context: Context, path: String, mimeType: String?) {
    val container = (context.applicationContext as StudyLockApp).container
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(container.fileStore.shareableUri(path), mimeType ?: "*/*")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No app can open this file", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun rememberContainer(): AppContainer = (LocalContext.current.applicationContext as StudyLockApp).container
