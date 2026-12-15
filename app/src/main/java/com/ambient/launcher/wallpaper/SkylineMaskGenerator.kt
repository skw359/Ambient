package com.ambient.launcher.wallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Automatic foreground ("depth") mask for user wallpapers: finds the skyline that separates sky
 * from mountains, buildings or trees. Port of tools/wallpapers/prepare_wallpapers.py (which also
 * refines bundled masks at full resolution).
 *
 * Output is resolution independent: one normalised skyline height per column, or null when the
 * image has no confident sky/ground separation (the clock then simply sits in front).
 */
object SkylineMaskGenerator {
    private const val WORK_W = 320
    private const val TOP_BAND = 0.08f
    private const val BOTTOM_BAND = 0.85f

    /** Returns normalised skyline heights (0 = top, 1 = bottom), one per working column. */
    fun compute(source: Bitmap): FloatArray? {
        val h = max(8, (WORK_W * source.height.toFloat() / source.width).toInt())
        val small = Bitmap.createScaledBitmap(source, WORK_W, h, true)
        val px = IntArray(WORK_W * h)
        small.getPixels(px, 0, WORK_W, 0, 0, WORK_W, h)
        if (small !== source) small.recycle()
        ImageMath.blur(px, WORK_W, h, radius = 1, passes = 1)
        return computeFromPixels(px, WORK_W, h)
    }

    /** Measurements behind the accept/reject decision (exposed for tests and tuning). */
    class Analysis(
        /** Normalised skyline (one value per column), before the acceptance checks. */
        val skyline: FloatArray?,
        /** Sky-likeness above the line minus below it, over the clock's columns (0..1). */
        val confidence: Float,
        /** Mean fine-detail energy just above and just below the line (clock columns). */
        val textureAbove: Float,
        val textureBelow: Float,
    ) {
        /**
         * Accept only a confident sky/ground split whose "sky" side is calm: either clearly
         * smoother than the side below it, or smooth in absolute terms (dark mountain silhouettes
         * are smoother than a cloudy sky, so the ratio alone is not enough). A false horizon on
         * furniture, fabric or foliage fails both.
         */
        val accepted: Boolean
            get() = skyline != null && confidence >= MIN_CONFIDENCE &&
                (textureAbove <= MAX_TEXTURE_RATIO * textureBelow + 0.004f || textureAbove <= MAX_SKY_TEXTURE)
    }

    // Tuned on bundled scenes and personal photos (see DepthMaskTest and tools/README.md).
    private const val MIN_CONFIDENCE = 0.45f
    private const val MAX_TEXTURE_RATIO = 0.6f
    private const val MAX_SKY_TEXTURE = 0.032f

    /** Pure core, usable from tests. */
    fun computeFromPixels(px: IntArray, w: Int, h: Int): FloatArray? = analyze(px, w, h).let { if (it.accepted) it.skyline else null }

    fun analyze(px: IntArray, w: Int, h: Int): Analysis {
        val n = w * h
        val lum = FloatArray(n)
        val ca = FloatArray(n)
        val cb = FloatArray(n)
        for (i in 0 until n) {
            val p = px[i]
            val r = ((p shr 16) and 0xff) / 255f
            val g = ((p shr 8) and 0xff) / 255f
            val b = (p and 0xff) / 255f
            lum[i] = 0.299f * r + 0.587f * g + 0.114f * b
            ca[i] = 2.5f * (r - g)
            cb[i] = 2.5f * ((r + g) / 2f - b)
        }
        val top = (TOP_BAND * h).toInt().coerceAtLeast(2)
        val bottom = (BOTTOM_BAND * h).toInt().coerceAtMost(h - 2)

        val sky = kMeans(lum, ca, cb, w, 0, top)
        val ground = kMeans(lum, ca, cb, w, bottom, h)
        val pSky = FloatArray(n)
        for (i in 0 until n) {
            val ds = nearest(sky, lum[i], ca[i], cb[i])
            val dg = nearest(ground, lum[i], ca[i], cb[i])
            pSky[i] = dg / (ds + dg + 1e-6f)
        }

        // Gradient term (strong vertical colour change) + region term (sky above, ground below).
        val grad = FloatArray(n)
        var gMax = 1e-6f
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val g = abs(lum[i + w] - lum[i - w]) + 0.8f * abs(cb[i + w] - cb[i - w]) / 2.5f +
                0.35f * abs(lum[i + 1] - lum[i - 1])
            grad[i] = g
            if (g > gMax) gMax = g
        }
        val cost = FloatArray(n)
        for (x in 0 until w) {
            var below = 0f
            for (y in 0 until h) below += pSky[y * w + x]
            var above = 0f
            for (y in 0 until h) {
                val i = y * w + x
                cost[i] = -grad[i] / gMax + 1.6f * (above + below) / h
                above += 1f - pSky[i]
                below -= pSky[i]
            }
        }
        val path = ImageMath.skylinePath(cost, w, h, top, bottom, maxStep = 4, smooth = 0.03f)

        // Over the clock's columns: sky-likeness and fine texture above vs. below the path.
        var above = 0f; var aboveN = 0; var below = 0f; var belowN = 0
        var texA = 0f; var texAN = 0; var texB = 0f; var texBN = 0
        val span = (0.15f * h).toInt()
        val gap = 2 // ignore the edge itself
        for (x in (0.3f * w).toInt() until (0.7f * w).toInt()) {
            val py = path[x]
            for (y in top until py) { above += pSky[y * w + x]; aboveN++ }
            for (y in py until min(h, py + span)) { below += pSky[y * w + x]; belowN++ }
            for (y in max(1, py - span) until py - gap) { texA += texture(lum, w, x, y); texAN++ }
            for (y in py + gap until min(h - 1, py + span)) { texB += texture(lum, w, x, y); texBN++ }
        }
        if (aboveN == 0 || belowN == 0) return Analysis(null, 0f, 0f, 0f)
        val confidence = above / aboveN - below / belowN
        // Light smoothing to suppress single-column noise.
        val skyline = FloatArray(w) { x ->
            val a = path[max(0, x - 1)]; val b = path[x]; val c = path[min(w - 1, x + 1)]
            (a + 2 * b + c) / 4f / h
        }
        return Analysis(
            skyline = skyline,
            confidence = confidence,
            textureAbove = if (texAN > 0) texA / texAN else 0f,
            textureBelow = if (texBN > 0) texB / texBN else 0f,
        )
    }

    /** Fine-detail energy at one pixel (absolute luminance differences to the right and below). */
    private fun texture(lum: FloatArray, w: Int, x: Int, y: Int): Float {
        val i = y * w + x
        return abs(lum[i + 1] - lum[i]) + abs(lum[i + w] - lum[i])
    }

    /** Draws an anti-aliased ALPHA_8 mask (opaque = foreground) for a skyline at [width] x [height]. */
    fun render(skyline: FloatArray, width: Int, height: Int): Bitmap {
        val mask = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8)
        val path = Path()
        val step = width.toFloat() / skyline.size
        path.moveTo(0f, height.toFloat())
        path.lineTo(0f, skyline[0] * height)
        skyline.forEachIndexed { i, v -> path.lineTo((i + 0.5f) * step, v * height) }
        path.lineTo(width.toFloat(), skyline.last() * height)
        path.lineTo(width.toFloat(), height.toFloat())
        path.close()
        Canvas(mask).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG))
        return mask
    }

    private fun kMeans(lum: FloatArray, ca: FloatArray, cb: FloatArray, w: Int, y0: Int, y1: Int, k: Int = 6): Array<FloatArray> {
        val count = (y1 - y0) * w
        val rnd = Random(7)
        val samples = min(count, 1500)
        val idx = IntArray(samples) { y0 * w + rnd.nextInt(count) }
        val cents = Array(k) { c -> idx[(c * samples) / k].let { floatArrayOf(lum[it], ca[it], cb[it]) } }
        val assign = IntArray(samples)
        repeat(8) {
            for (s in 0 until samples) {
                val i = idx[s]
                var best = Float.MAX_VALUE
                for (c in 0 until k) {
                    val d = sq(lum[i] - cents[c][0]) + sq(ca[i] - cents[c][1]) + sq(cb[i] - cents[c][2])
                    if (d < best) { best = d; assign[s] = c }
                }
            }
            val sums = Array(k) { FloatArray(4) }
            for (s in 0 until samples) {
                val i = idx[s]; val c = assign[s]
                sums[c][0] += lum[i]; sums[c][1] += ca[i]; sums[c][2] += cb[i]; sums[c][3] += 1f
            }
            for (c in 0 until k) if (sums[c][3] > 0) {
                cents[c][0] = sums[c][0] / sums[c][3]
                cents[c][1] = sums[c][1] / sums[c][3]
                cents[c][2] = sums[c][2] / sums[c][3]
            }
        }
        return cents
    }

    private fun nearest(cents: Array<FloatArray>, l: Float, a: Float, b: Float): Float {
        var best = Float.MAX_VALUE
        for (c in cents) {
            val d = sq(l - c[0]) + sq(a - c[1]) + sq(b - c[2])
            if (d < best) best = d
        }
        return best
    }

    private fun sq(v: Float) = v * v
}
