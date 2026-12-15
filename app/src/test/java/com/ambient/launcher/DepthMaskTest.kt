package com.ambient.launcher

import com.ambient.launcher.wallpaper.ImageMath
import com.ambient.launcher.wallpaper.SkylineMaskGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class DepthMaskTest {
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    /** Blue gradient sky above a dark triangular mountain with some texture. */
    private fun mountainScene(w: Int, h: Int, peakX: Int, peakY: Int, baseY: Int): Pair<IntArray, IntArray> {
        val px = IntArray(w * h)
        val truth = IntArray(w) // skyline row per column
        val rnd = Random(3)
        for (x in 0 until w) {
            val slope = (baseY - peakY).toFloat() / (w / 2)
            truth[x] = (peakY + abs(x - peakX) * slope).toInt().coerceAtMost(baseY)
        }
        for (y in 0 until h) for (x in 0 until w) {
            px[y * w + x] = if (y < truth[x]) {
                val t = y.toFloat() / h
                rgb((90 + 60 * t).toInt(), (140 + 50 * t).toInt(), 230)
            } else {
                val n = rnd.nextInt(18)
                rgb(55 + n, 48 + n, 40 + n)
            }
        }
        return px to truth
    }

    @Test
    fun skylinePathFollowsCheapestRow() {
        val w = 40
        val h = 30
        val cost = FloatArray(w * h) { 1f }
        for (x in 0 until w) cost[(10 + x / 8) * w + x] = -5f // a gently descending valley
        val path = ImageMath.skylinePath(cost, w, h, 0, h, maxStep = 2, smooth = 0.01f)
        for (x in 0 until w) assertEquals(10 + x / 8, path[x])
    }

    @Test
    fun skylinePathHonoursBand() {
        val w = 10
        val h = 20
        val cost = FloatArray(w * h) { 0f }
        for (x in 0 until w) cost[2 * w + x] = -10f // best row is outside the band
        val path = ImageMath.skylinePath(cost, w, h, 5, 15, maxStep = 1, smooth = 0f)
        assertTrue(path.all { it in 5 until 15 })
    }

    @Test
    fun findsTheMountainSkyline() {
        val w = 320
        val h = 180
        val (px, truth) = mountainScene(w, h, peakX = 160, peakY = 50, baseY = 130)
        val skyline = SkylineMaskGenerator.computeFromPixels(px, w, h)
        assertNotNull("a clear sky/mountain split should be detected", skyline)
        // Within the clock's columns the detected skyline is within a few pixels of the truth.
        for (x in (0.3f * w).toInt() until (0.7f * w).toInt()) {
            val err = abs(skyline!![x] * h - truth[x])
            assertTrue("column $x off by $err", err <= 4f)
        }
    }

    @Test
    fun rejectsImagesWithoutASky() {
        val w = 160
        val h = 90
        val rnd = Random(9)
        val noise = IntArray(w * h) { rgb(rnd.nextInt(256), rnd.nextInt(256), rnd.nextInt(256)) }
        assertNull(SkylineMaskGenerator.computeFromPixels(noise, w, h))
    }

    @Test
    fun rejectsFalseHorizonOnTexturedSurfaces() {
        // A knit blanket (bluish, busy) above a different textured surface: colours split cleanly,
        // but nothing above the line is calm enough to be sky. Indoor photos look like this.
        val w = 320
        val h = 180
        val rnd = Random(11)
        val px = IntArray(w * h) { i ->
            val y = i / w
            val x = i % w
            val weave = if ((x / 3 + y / 3) % 2 == 0) 34 else -34
            val n = rnd.nextInt(20) - 10
            if (y < 80) rgb(100 + weave + n, 120 + weave + n, 130 + weave + n)
            else rgb(205 + weave / 2 + n, 200 + weave / 2 + n, 195 + weave / 2 + n)
        }
        ImageMath.blur(px, w, h, radius = 1, passes = 1)
        val a = SkylineMaskGenerator.analyze(px, w, h)
        assertFalse("conf=${a.confidence} above=${a.textureAbove} below=${a.textureBelow}", a.accepted)
    }

    @Test
    fun blurKeepsFlatColourFlat() {
        val w = 24
        val h = 16
        val c = rgb(10, 120, 200)
        val px = IntArray(w * h) { c }
        ImageMath.blur(px, w, h, radius = 3)
        assertTrue(px.all { it == c })
    }

    @Test
    fun regionStatsAveragesColourAndLuma() {
        val w = 4
        val h = 2
        val px = IntArray(w * h) { if (it % 2 == 0) rgb(0, 0, 0) else rgb(255, 255, 255) }
        val (color, luma) = ImageMath.regionStats(px, w, h, 0f, 0f, 1f, 1f)
        assertEquals(127, (color shr 16) and 0xff)
        assertEquals(0.5f, luma, 0.01f)
    }
}
