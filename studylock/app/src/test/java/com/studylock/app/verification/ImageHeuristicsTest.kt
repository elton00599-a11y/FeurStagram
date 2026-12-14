package com.studylock.app.verification

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ImageHeuristicsTest {
    private val w = 200
    private val h = 200

    private fun gray(v: Int) = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    private fun result(pixels: IntArray) = ImageHeuristics.evaluate(ImageHeuristics.analyze(pixels, w, h))

    @Test fun blackImageIsRejectedAsTooDark() {
        val r = result(IntArray(w * h) { gray(5) })
        assertTrue(r is ImageHeuristics.Result.Rejected && r.reason.contains("karanlık"))
    }

    @Test fun blankWhitePageIsRejected() {
        assertTrue(result(IntArray(w * h) { gray(240) }) is ImageHeuristics.Result.Rejected)
    }

    @Test fun smoothGradientWithoutWritingIsRejected() {
        // Varied brightness (passes the std-dev check) but no sharp strokes.
        val r = result(IntArray(w * h) { i -> gray(60 + (i / w)) })
        assertTrue(r is ImageHeuristics.Result.Rejected)
    }

    @Test fun pageWithLinesOfTextIsPlausible() {
        val rnd = Random(7)
        val px = IntArray(w * h) { gray(235) }
        // Simulated handwriting: short dark strokes on every 12th row band.
        for (line in 10 until h - 10 step 12) {
            var x = 8
            while (x < w - 8) {
                val len = 2 + rnd.nextInt(6)
                for (dx in 0 until len) for (dy in 0 until 3) px[(line + dy) * w + x + dx] = gray(30)
                x += len + 2 + rnd.nextInt(4)
            }
        }
        assertTrue(result(px) == ImageHeuristics.Result.Plausible)
    }

    @Test fun darkModeScreenshotIsAllowedForGallery() {
        val rnd = Random(9)
        // Dark background with light text strokes (dark-mode app screenshot).
        val px = IntArray(w * h) { gray(18) }
        for (line in 10 until h - 10 step 12) {
            var x = 8
            while (x < w - 8) {
                val len = 2 + rnd.nextInt(6)
                for (dx in 0 until len) for (dy in 0 until 3) px[(line + dy) * w + x + dx] = gray(200)
                x += len + 2 + rnd.nextInt(4)
            }
        }
        val stats = ImageHeuristics.analyze(px, w, h)
        assertTrue(ImageHeuristics.evaluate(stats, allowDark = true) == ImageHeuristics.Result.Plausible)
    }
}
