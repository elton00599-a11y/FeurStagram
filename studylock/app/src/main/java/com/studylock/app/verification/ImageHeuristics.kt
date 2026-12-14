package com.studylock.app.verification

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Cheap on-device sanity checks for a proof photo, run before (or instead of) the AI check.
 * They catch the obvious cheats: a covered lens, a photo of the ceiling, a blank page.
 *
 * Works on raw ARGB pixels so it is unit-testable without Android.
 */
object ImageHeuristics {

    data class Stats(val meanLuma: Double, val lumaStdDev: Double, val edgeDensity: Double)

    sealed interface Result {
        data object Plausible : Result
        data class Rejected(val reason: String) : Result
    }

    const val MIN_MEAN_LUMA = 35.0
    const val MIN_STD_DEV = 14.0
    const val MIN_EDGE_DENSITY = 0.015
    private const val EDGE_THRESHOLD = 40

    fun analyze(pixels: IntArray, width: Int, height: Int): Stats {
        require(pixels.size == width * height && width > 1 && height > 1)
        val luma = IntArray(pixels.size) { i ->
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            (r * 299 + g * 587 + b * 114) / 1000
        }
        var sum = 0.0
        for (v in luma) sum += v
        val mean = sum / luma.size
        var sq = 0.0
        for (v in luma) sq += (v - mean) * (v - mean)
        val std = sqrt(sq / luma.size)

        // Fraction of pixels with a strong horizontal or vertical gradient: handwriting and
        // printed text produce many short, sharp edges; a wall or blank sheet produces almost none.
        var edges = 0
        var samples = 0
        for (y in 0 until height - 1) {
            val row = y * width
            for (x in 0 until width - 1) {
                val c = luma[row + x]
                val dx = abs(c - luma[row + x + 1])
                val dy = abs(c - luma[row + x + width])
                if (dx + dy > EDGE_THRESHOLD) edges++
                samples++
            }
        }
        return Stats(mean, std, edges.toDouble() / samples)
    }

    /** [allowDark]: screenshots in dark mode are legitimately dark, so only camera photos fail on darkness. */
    fun evaluate(stats: Stats, allowDark: Boolean = false): Result = when {
        !allowDark && stats.meanLuma < MIN_MEAN_LUMA ->
            Result.Rejected("Fotoğraf çok karanlık. Işığı açıp tekrar çekin.")
        stats.lumaStdDev < MIN_STD_DEV ->
            Result.Rejected("Görsel boş görünüyor. Bitmiş ödevinizi gösteren bir görsel gönderin.")
        stats.edgeDensity < MIN_EDGE_DENSITY ->
            Result.Rejected("Görselde yazı görünmüyor. Bitmiş ödevinizin net bir görselini gönderin.")
        else -> Result.Plausible
    }
}
