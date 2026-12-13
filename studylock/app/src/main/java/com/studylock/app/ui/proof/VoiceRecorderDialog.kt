package com.studylock.app.ui.proof

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.studylock.app.verification.ProofVerifier
import kotlinx.coroutines.delay
import java.io.File

/** Thin wrapper over MediaRecorder writing AAC/M4A. */
private class Recorder(context: Context, val file: File) {
    private val recorder: MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()

    fun start() {
        recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        recorder.setAudioEncodingBitRate(96_000)
        recorder.setAudioSamplingRate(44_100)
        recorder.setMaxDuration(MAX_MS.toInt())
        recorder.setOutputFile(file.path)
        recorder.prepare()
        recorder.start()
    }

    /** Returns false if the recording is unusable (e.g. stopped before any audio was written). */
    fun stop(): Boolean = try {
        recorder.stop(); true
    } catch (e: RuntimeException) {
        false
    } finally {
        recorder.release()
    }

    fun release() = runCatching { recorder.release() }

    companion object { const val MAX_MS = 5 * 60 * 1000L }
}

@Composable
fun VoiceRecorderDialog(newFile: () -> File, onDismiss: () -> Unit, onRecorded: (File) -> Unit) {
    val context = LocalContext.current
    var recorder by remember { mutableStateOf<Recorder?>(null) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    val minMs = ProofVerifier.MIN_VOICE_MS

    LaunchedEffect(recorder) {
        val started = System.currentTimeMillis()
        while (recorder != null) {
            elapsedMs = System.currentTimeMillis() - started
            delay(200)
        }
    }
    DisposableEffect(Unit) {
        onDispose { recorder?.let { it.release(); it.file.delete() } }
    }

    fun cancel() {
        recorder?.let { it.release(); it.file.delete() }
        recorder = null
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = ::cancel,
        title = { Text("Voice note") },
        text = {
            Column {
                Text(
                    when {
                        error != null -> error!!
                        recorder == null -> "Record yourself, e.g. reading your text aloud or practising vocabulary. At least ${minMs / 1000} seconds."
                        else -> "Recording… %d:%02d".format(elapsedMs / 60000, (elapsedMs / 1000) % 60)
                    },
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                if (recorder != null) {
                    LinearProgressIndicator(
                        progress = { (elapsedMs.toFloat() / minMs).coerceAtMost(1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            val r = recorder
            if (r == null) {
                TextButton(onClick = {
                    val rec = Recorder(context, newFile())
                    try {
                        rec.start(); error = null; recorder = rec
                    } catch (e: Exception) {
                        rec.release(); rec.file.delete(); error = "Microphone unavailable: ${e.message}"
                    }
                }) { Text("Start recording") }
            } else {
                TextButton(enabled = elapsedMs >= minMs, onClick = {
                    recorder = null
                    if (r.stop()) onRecorded(r.file) else { r.file.delete(); error = "Recording failed. Try again." }
                }) { Text("Stop & submit") }
            }
        },
        dismissButton = { TextButton(onClick = ::cancel) { Text("Cancel") } },
    )
}
