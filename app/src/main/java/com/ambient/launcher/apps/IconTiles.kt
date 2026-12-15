package com.ambient.launcher.apps

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Corner radius of app tiles as a fraction of their size (matches the reference proportions). */
const val TILE_CORNER_FRACTION = 0.19f

/** Corner radius of wide (16:9 banner) tiles as a fraction of their height. */
const val WIDE_TILE_CORNER_FRACTION = 0.17f

/** Aspect ratio of wide tiles: the Android TV banner shape. */
const val WIDE_TILE_ASPECT = 16f / 9f

/**
 * Renders square, rounded app tiles in the style of the references: an app's TV banner set on a
 * colour field taken from the banner's edges, a full-bleed adaptive icon, or a legacy icon on a
 * neutral tile. Rendering happens once per app version and is cached in memory and on disk.
 */
object TileRenderer {
    fun render(pm: PackageManager, entry: AppEntry, size: Int): Bitmap? {
        val ai = try {
            pm.getActivityInfo(entry.component, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            return null
        }
        val banner: Drawable? = runCatching { ai.loadBanner(pm) ?: ai.applicationInfo.loadBanner(pm) }.getOrNull()
        val icon: Drawable? = runCatching { ai.loadIcon(pm) }.getOrNull()

        val content = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(content)
        when {
            banner != null && drawBanner(canvas, banner, size, preferAdaptive = icon is AdaptiveIconDrawable) -> Unit
            icon is AdaptiveIconDrawable -> drawAdaptive(canvas, icon, size)
            icon != null -> drawLegacy(canvas, icon, size)
            else -> canvas.drawColor(NEUTRAL)
        }
        return roundCorners(content, size, size, size * TILE_CORNER_FRACTION)
    }

    /**
     * Renders a wide 16:9 tile: the app's TV banner edge to edge (the way TV home screens show
     * apps), or, for apps without a banner, their icon centred on its own background colour.
     */
    fun renderWide(pm: PackageManager, entry: AppEntry, width: Int, height: Int): Bitmap? {
        val ai = try {
            pm.getActivityInfo(entry.component, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            return null
        }
        val banner: Drawable? = runCatching { ai.loadBanner(pm) ?: ai.applicationInfo.loadBanner(pm) }.getOrNull()
        val icon: Drawable? = runCatching { ai.loadIcon(pm) }.getOrNull()

        val content = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(content)
        canvas.drawColor(NEUTRAL)
        when {
            banner != null -> drawWideBanner(canvas, banner, width, height)
            icon is AdaptiveIconDrawable -> drawWideAdaptive(canvas, icon, width, height)
            icon != null -> {
                val s = (height * 0.62f).roundToInt()
                val x = (width - s) / 2
                val y = (height - s) / 2
                icon.setBounds(x, y, x + s, y + s)
                icon.draw(canvas)
            }
        }
        return roundCorners(content, width, height, height * WIDE_TILE_CORNER_FRACTION)
    }

    /** Banners are 16:9 by spec; any other shape is fitted and padded with its own edge colour. */
    private fun drawWideBanner(canvas: Canvas, banner: Drawable, width: Int, height: Int) {
        val iw = banner.intrinsicWidth
        val ih = banner.intrinsicHeight
        val aspect = if (iw > 0 && ih > 0) iw.toFloat() / ih else WIDE_TILE_ASPECT
        if (abs(aspect - width.toFloat() / height) < 0.05f) {
            banner.setBounds(0, 0, width, height)
            banner.draw(canvas)
            return
        }
        val scale = minOf(width / aspect, height.toFloat()) / height
        val bh = (height * scale).roundToInt()
        val bw = (bh * aspect).roundToInt()
        val raster = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        banner.setBounds(0, 0, bw, bh)
        banner.draw(Canvas(raster))
        val edge = rowStats(raster, 0).mean
        if (Color.alpha(edge) > 200) canvas.drawColor(opaque(edge))
        canvas.drawBitmap(raster, (width - bw) / 2f, (height - bh) / 2f, Paint(Paint.FILTER_BITMAP_FLAG))
        raster.recycle()
    }

    private fun drawWideAdaptive(canvas: Canvas, icon: AdaptiveIconDrawable, width: Int, height: Int) {
        // Background layer stretched over the whole tile; foreground at roughly icon size.
        val bgSize = (maxOf(width, height) * 1.5f).roundToInt()
        val bx = (width - bgSize) / 2
        val by = (height - bgSize) / 2
        icon.background?.let { it.setBounds(bx, by, bx + bgSize, by + bgSize); it.draw(canvas) }
        val fgSize = (height * 1.4f).roundToInt()
        val fx = (width - fgSize) / 2
        val fy = (height - fgSize) / 2
        icon.foreground?.let { it.setBounds(fx, fy, fx + fgSize, fy + fgSize); it.draw(canvas) }
    }

    /**
     * Draws the banner letterboxed into the square tile. Returns false when the banner's edges are
     * not a flat colour and an adaptive icon is available, which then looks cleaner.
     */
    private fun drawBanner(canvas: Canvas, banner: Drawable, size: Int, preferAdaptive: Boolean): Boolean {
        val bw = (size * 1.14f).roundToInt()
        val bh = (bw * 9f / 16f).roundToInt()
        val raster = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        banner.setBounds(0, 0, bw, bh)
        banner.draw(Canvas(raster))

        val top = rowStats(raster, 0)
        val bottom = rowStats(raster, bh - 1)
        val flat = top.std < 14f && bottom.std < 14f && colorDistance(top.mean, bottom.mean) < 40f &&
            Color.alpha(top.mean) > 200 && Color.alpha(bottom.mean) > 200
        if (!flat && preferAdaptive) {
            raster.recycle()
            return false
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (flat) {
            canvas.drawColor(blend(top.mean, bottom.mean))
        } else {
            // Extend the banner's own edge colours vertically for gradient banners.
            paint.shader = LinearGradient(
                0f, 0f, 0f, size.toFloat(),
                opaque(top.mean), opaque(bottom.mean), Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
            paint.shader = null
        }
        val left = (size - bw) / 2f
        val topY = (size - bh) / 2f
        canvas.drawBitmap(raster, left, topY, paint)
        raster.recycle()
        return true
    }

    private fun drawAdaptive(canvas: Canvas, icon: AdaptiveIconDrawable, size: Int) {
        // Layers are 108 units with a 72-unit visible viewport: scale so the viewport fills the tile.
        val inset = size / 4
        val bounds = android.graphics.Rect(-inset, -inset, size + inset, size + inset)
        icon.background?.let { it.bounds = bounds; it.draw(canvas) }
        icon.foreground?.let { it.bounds = bounds; it.draw(canvas) }
    }

    private fun drawLegacy(canvas: Canvas, icon: Drawable, size: Int) {
        canvas.drawColor(NEUTRAL)
        val s = (size * 0.64f).roundToInt()
        val o = (size - s) / 2
        icon.setBounds(o, o, o + s, o + s)
        icon.draw(canvas)
    }

    private val NEUTRAL = Color.rgb(44, 44, 48)

    private fun roundCorners(content: Bitmap, width: Int, height: Int, r: Float): Bitmap {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(content, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        Canvas(out).drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), r, r, paint)
        content.recycle()
        return out
    }

    private class Stats(val mean: Int, val std: Float)

    private fun rowStats(b: Bitmap, y: Int): Stats {
        val w = b.width
        val px = IntArray(w)
        b.getPixels(px, 0, w, 0, y, w, 1)
        var r = 0.0; var g = 0.0; var bl = 0.0; var a = 0.0
        px.forEach { r += Color.red(it); g += Color.green(it); bl += Color.blue(it); a += Color.alpha(it) }
        r /= w; g /= w; bl /= w; a /= w
        var v = 0.0
        px.forEach {
            val dr = Color.red(it) - r; val dg = Color.green(it) - g; val db = Color.blue(it) - bl
            v += dr * dr + dg * dg + db * db
        }
        return Stats(Color.argb(a.roundToInt(), r.roundToInt(), g.roundToInt(), bl.roundToInt()), sqrt(v / w / 3).toFloat())
    }

    private fun colorDistance(a: Int, b: Int): Float =
        (abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b))).toFloat()

    private fun blend(a: Int, b: Int) = Color.rgb(
        (Color.red(a) + Color.red(b)) / 2, (Color.green(a) + Color.green(b)) / 2, (Color.blue(a) + Color.blue(b)) / 2,
    )

    private fun opaque(c: Int) = Color.rgb(Color.red(c), Color.green(c), Color.blue(c))
}

/** Memory + disk cache of rendered tiles, keyed by app version so updates refresh the artwork. */
class IconCache(private val context: Context) {
    private val memory = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
    private val dir = File(context.cacheDir, "tiles").apply { mkdirs() }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val renderDispatcher = Dispatchers.IO.limitedParallelism(2)

    /** [height] 0 means a square tile of [width]; otherwise a wide tile of [width] x [height]. */
    private fun cacheKey(entry: AppEntry, width: Int, height: Int) =
        if (height == 0) "${entry.key}|${entry.versionStamp}|$width|v1"
        else "${entry.key}|${entry.versionStamp}|${width}x$height|wide1"

    fun peek(entry: AppEntry, width: Int, height: Int = 0): ImageBitmap? = memory.get(cacheKey(entry, width, height))

    suspend fun get(entry: AppEntry, width: Int, height: Int = 0): ImageBitmap? {
        val key = cacheKey(entry, width, height)
        memory.get(key)?.let { return it }
        return withContext(renderDispatcher) {
            memory.get(key)?.let { return@withContext it }
            val file = File(dir, sha1(key) + ".png")
            val fromDisk = if (file.exists()) BitmapFactory.decodeFile(file.path) else null
            val bitmap = fromDisk ?: try {
                val pm = context.packageManager
                val rendered = if (height == 0) TileRenderer.render(pm, entry, width)
                else TileRenderer.renderWide(pm, entry, width, height)
                rendered?.also { bmp ->
                    runCatching { file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                }
            } catch (e: RuntimeException) {
                Log.w("AmbientIcons", "Tile render failed for ${entry.key}", e)
                null
            }
            bitmap?.let { b ->
                b.prepareToDraw()
                b.asImageBitmap().also { memory.put(key, it) }
            }
        }
    }

    /** Drops cached tiles for a package (memory entries are keyed by version and age out). */
    fun invalidate(packageName: String) {
        memory.snapshot().keys.filter { it.startsWith("$packageName/") }.forEach { memory.remove(it) }
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
