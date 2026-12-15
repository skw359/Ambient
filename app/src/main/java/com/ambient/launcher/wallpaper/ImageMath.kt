package com.ambient.launcher.wallpaper

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Small, allocation-light image helpers operating on packed ARGB int arrays. */
object ImageMath {
    /**
     * Approximate Gaussian blur: [passes] box-blur passes in each direction (three by default).
     * Intended for small (~240 x 135) backdrop bitmaps, where it takes a few milliseconds.
     */
    fun blur(pixels: IntArray, w: Int, h: Int, radius: Int, passes: Int = 3) {
        if (radius < 1) return
        val tmp = IntArray(pixels.size)
        repeat(passes) {
            boxHorizontal(pixels, tmp, w, h, radius)
            boxVertical(tmp, pixels, w, h, radius)
        }
    }

    private fun boxHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        for (y in 0 until h) {
            val row = y * w
            var a = 0; var rr = 0; var g = 0; var b = 0
            for (i in -r..r) {
                val p = src[row + i.coerceIn(0, w - 1)]
                a += p ushr 24; rr += (p shr 16) and 0xff; g += (p shr 8) and 0xff; b += p and 0xff
            }
            for (x in 0 until w) {
                dst[row + x] = ((a / div) shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (b / div)
                val pOut = src[row + (x - r).coerceIn(0, w - 1)]
                val pIn = src[row + (x + r + 1).coerceIn(0, w - 1)]
                a += (pIn ushr 24) - (pOut ushr 24)
                rr += ((pIn shr 16) and 0xff) - ((pOut shr 16) and 0xff)
                g += ((pIn shr 8) and 0xff) - ((pOut shr 8) and 0xff)
                b += (pIn and 0xff) - (pOut and 0xff)
            }
        }
    }

    private fun boxVertical(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        for (x in 0 until w) {
            var a = 0; var rr = 0; var g = 0; var b = 0
            for (i in -r..r) {
                val p = src[i.coerceIn(0, h - 1) * w + x]
                a += p ushr 24; rr += (p shr 16) and 0xff; g += (p shr 8) and 0xff; b += p and 0xff
            }
            for (y in 0 until h) {
                dst[y * w + x] = ((a / div) shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (b / div)
                val pOut = src[(y - r).coerceIn(0, h - 1) * w + x]
                val pIn = src[(y + r + 1).coerceIn(0, h - 1) * w + x]
                a += (pIn ushr 24) - (pOut ushr 24)
                rr += ((pIn shr 16) and 0xff) - ((pOut shr 16) and 0xff)
                g += ((pIn shr 8) and 0xff) - ((pOut shr 8) and 0xff)
                b += (pIn and 0xff) - (pOut and 0xff)
            }
        }
    }

    /** Average colour (packed RGB) and mean luminance (0..1) of a rectangular region. */
    fun regionStats(pixels: IntArray, w: Int, h: Int, x0: Float, y0: Float, x1: Float, y1: Float): Pair<Int, Float> {
        val xs = (x0 * w).toInt().coerceIn(0, w - 1)
        val xe = (x1 * w).toInt().coerceIn(xs + 1, w)
        val ys = (y0 * h).toInt().coerceIn(0, h - 1)
        val ye = (y1 * h).toInt().coerceIn(ys + 1, h)
        var r = 0L; var g = 0L; var b = 0L; var n = 0L
        for (y in ys until ye) for (x in xs until xe) {
            val p = pixels[y * w + x]
            r += (p shr 16) and 0xff; g += (p shr 8) and 0xff; b += p and 0xff; n++
        }
        val ar = (r / n).toInt(); val ag = (g / n).toInt(); val ab = (b / n).toInt()
        val luma = (0.299f * ar + 0.587f * ag + 0.114f * ab) / 255f
        return ((ar shl 16) or (ag shl 8) or ab) to luma
    }

    /**
     * Minimum-cost left-to-right path through [cost] (row-major, w x h), constrained to rows
     * [top, bottom) with at most [maxStep] rows of vertical movement per column and a penalty of
     * [smooth] per row moved. Used to find a skyline.
     */
    fun skylinePath(cost: FloatArray, w: Int, h: Int, top: Int, bottom: Int, maxStep: Int, smooth: Float): IntArray {
        val t = top.coerceIn(0, h - 1)
        val bt = bottom.coerceIn(t + 1, h)
        var acc = FloatArray(h) { y -> if (y in t until bt) cost[y * w] else INF }
        val next = FloatArray(h)
        val back = Array(w) { IntArray(h) }
        for (x in 1 until w) {
            for (y in 0 until h) {
                if (y !in t until bt) { next[y] = INF; continue }
                var best = INF
                var arg = y
                for (d in -maxStep..maxStep) {
                    val py = y - d
                    if (py < t || py >= bt) continue
                    val c = acc[py] + smooth * abs(d)
                    if (c < best) { best = c; arg = py }
                }
                next[y] = best + cost[y * w + x]
                back[x][y] = arg
            }
            acc = next.copyOf()
        }
        val path = IntArray(w)
        var y = t
        var best = INF
        for (i in t until bt) if (acc[i] < best) { best = acc[i]; y = i }
        path[w - 1] = y
        for (x in w - 1 downTo 1) {
            y = back[x][y]
            path[x - 1] = y
        }
        return path
    }

    private const val INF = 1e30f

    fun clamp01(v: Float) = max(0f, min(1f, v))
}
