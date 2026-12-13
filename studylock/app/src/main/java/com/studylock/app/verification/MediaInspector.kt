package com.studylock.app.verification

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

/** Android-side helpers that turn proof files into something the checks can look at. */
object MediaInspector {

    /** Decodes a photo, downsampled so its longest side is about [maxSide] px, upright per EXIF. */
    fun decodeSampled(file: File, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val rotation = runCatching { ExifInterface(file.path).rotationDegrees }.getOrDefault(0)
        if (rotation == 0) return bmp
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
    }

    fun heuristics(bitmap: Bitmap): ImageHeuristics.Stats {
        val small = Bitmap.createScaledBitmap(bitmap, 256, 256 * bitmap.height / bitmap.width.coerceAtLeast(1), true)
        val px = IntArray(small.width * small.height)
        small.getPixels(px, 0, small.width, 0, 0, small.width, small.height)
        return ImageHeuristics.analyze(px, small.width, small.height)
    }

    data class PdfInfo(val pageCount: Int, val firstPage: Bitmap?)

    /** Opens the PDF with the platform renderer: a corrupt or encrypted file throws here. */
    fun inspectPdf(file: File, renderWidth: Int = 1200): PdfInfo =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                val count = renderer.pageCount
                val bitmap = if (count > 0) renderer.openPage(0).use { page ->
                    val h = (renderWidth.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                    Bitmap.createBitmap(renderWidth, h, Bitmap.Config.ARGB_8888).also {
                        it.eraseColor(Color.WHITE) // PDFs render onto transparent pixels otherwise
                        page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                } else null
                PdfInfo(count, bitmap)
            }
        }

    fun audioDurationMs(file: File): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.path)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: RuntimeException) {
            0L
        } finally {
            r.release()
        }
    }

    fun toJpeg(bitmap: Bitmap, maxSide: Int = 1568, quality: Int = 85): ByteArray {
        val scale = maxSide.toFloat() / max(bitmap.width, bitmap.height)
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(
            bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true
        ) else bitmap
        return ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            out.toByteArray()
        }
    }
}
