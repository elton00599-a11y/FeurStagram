package com.studylock.app.data.files

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Owns every file StudyLock keeps: reference material and proofs live in app-private storage,
 * so they survive the original being deleted and no other app can swap them out.
 */
class FileStore(private val context: Context) {

    private val root: File = File(context.filesDir, "studylock").apply { mkdirs() }
    val referencesDir: File = File(root, "references").apply { mkdirs() }
    val proofsDir: File = File(root, "proofs").apply { mkdirs() }

    data class ImportedFile(val file: File, val displayName: String, val mimeType: String)

    /** Copies a SAF/content URI into [dir]. Rejects files larger than [maxBytes]. */
    suspend fun import(uri: Uri, dir: File, maxBytes: Long = MAX_IMPORT_BYTES): ImportedFile =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri) ?: "application/octet-stream"
            val name = displayName(resolver, uri) ?: "file"
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                ?: name.substringAfterLast('.', "bin")
            val target = File(dir, "${UUID.randomUUID()}.$ext")
            val input = resolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
            input.use { src ->
                target.outputStream().use { dst ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val read = src.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > maxBytes) {
                            dst.close(); target.delete()
                            throw IOException("File is larger than ${maxBytes / (1024 * 1024)} MB")
                        }
                        dst.write(buffer, 0, read)
                    }
                }
            }
            ImportedFile(target, name, mime)
        }

    /**
     * When an image was taken or created (epoch ms), or null if nothing trustworthy is known.
     * Tries MediaStore's DATE_TAKEN (also set for screenshots), then the EXIF capture time,
     * then the file's modification date as reported by the provider.
     */
    suspend fun imageCreatedAt(uri: Uri, copy: File): Long? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        fun column(name: String): Long? = runCatching {
            resolver.query(uri, arrayOf(name), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
            }
        }.getOrNull()?.takeIf { it > 0 }

        column(MediaStore.MediaColumns.DATE_TAKEN)
            ?: exifTime(copy)
            ?: column(MediaStore.MediaColumns.DATE_MODIFIED)?.let { it * 1000 } // seconds
    }

    private fun exifTime(file: File): Long? = runCatching {
        val exif = ExifInterface(file.path)
        exif.dateTimeOriginal ?: exif.dateTimeDigitized ?: exif.dateTime
    }.getOrNull()?.takeIf { it > 0 }

    fun newProofFile(extension: String): File = File(proofsDir, "${UUID.randomUUID()}.$extension")

    fun delete(path: String) {
        val f = File(path)
        // Only ever delete inside our own directory.
        if (f.canonicalPath.startsWith(root.canonicalPath)) f.delete()
    }

    /** content:// URI another app can open read-only (e.g. a PDF viewer). */
    fun shareableUri(path: String): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", File(path))

    private fun displayName(resolver: ContentResolver, uri: Uri): String? =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    companion object {
        const val MAX_IMPORT_BYTES = 25L * 1024 * 1024
    }
}
