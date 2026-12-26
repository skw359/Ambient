package com.ambient.launcher.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
import com.ambient.launcher.core.toHardware
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

/** A wallpaper decoded for the current screen, with everything derived from it precomputed. */
@Immutable
class LoadedWallpaper(
    val id: String,
    /** Full-screen image, centre-cropped to the window size (a hardware bitmap where possible). */
    val image: ImageBitmap,
    /** 1/8-scale blurred copy used as the backdrop behind glass surfaces. */
    val backdrop: ImageBitmap,
    /** Foreground mask (alpha = foreground), same size as [image], or null for no depth effect. */
    val mask: ImageBitmap?,
    /** Average colour of the sky behind the clock, used to tint the clock gradient. */
    val clockTint: Color,
    /** Mean luminance (0..1) of the top band and the bottom band, used to tune scrims. */
    val topLuma: Float,
    val bottomLuma: Float,
)

/**
 * Decodes wallpapers at exactly the display resolution, off the main thread. The blurred backdrop,
 * tint and depth mask are produced here once per wallpaper so rendering never does image work.
 */
class WallpaperLoader(private val context: Context) {
    private val skylineDir = File(context.filesDir, "skylines").apply { mkdirs() }

    suspend fun load(entry: WallpaperEntry, width: Int, height: Int, depth: Boolean): LoadedWallpaper? =
        withContext(Dispatchers.IO) {
            try {
                // The home screen stays black until the first wallpaper is ready, so the full-size
                // image is decoded alongside the two others. Those take turns: three decodes at once
                // compete with the main thread while it builds the home screen, and start slower.
                coroutineScope {
                    val blurred = async { backdropFor(entry, width, height) }
                    val mask = async {
                        blurred.join()
                        if (depth) maskFor(entry, width, height) else null
                    }
                    val image = decodeCover(entry, width, height)
                    val (backdrop, stats) = blurred.await()
                    if (image == null) return@coroutineScope null
                    // Legibility scrims are baked in once instead of being drawn over the screen
                    // every frame (saves ~70% of a full-screen fill per frame on fill-rate bound GPUs).
                    bakeScrims(image, stats)
                    LoadedWallpaper(
                        id = entry.id,
                        image = image.toHardware().asImageBitmap(),
                        backdrop = backdrop.asImageBitmap(),
                        mask = mask.await()?.asImageBitmap(),
                        clockTint = Color(0xFF000000.toInt() or stats.tint),
                        topLuma = stats.topLuma,
                        bottomLuma = stats.bottomLuma,
                    )
                }
            } catch (e: CancellationException) {
                throw e // a newer wallpaper request replaced this one
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load wallpaper ${entry.id}", e)
                null
            } catch (e: OutOfMemoryError) {
                Log.e(TAG, "Out of memory loading wallpaper ${entry.id}", e)
                null
            }
        }

    /** Small decode used for settings thumbnails. */
    suspend fun thumbnail(entry: WallpaperEntry, width: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching { decodeCover(entry, width, (width * 9f / 16f).roundToInt()) }.getOrNull()
    }

    private fun open(entry: WallpaperEntry): InputStream = when (val s = entry.source) {
        is WallpaperSource.Asset -> context.assets.open("wallpapers/" + s.image)
        is WallpaperSource.UserFile -> FileInputStream(s.file)
    }

    private fun bounds(entry: WallpaperEntry): BitmapFactory.Options {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(entry).use { BitmapFactory.decodeStream(it, null, o) }
        return o
    }

    private fun orientation(entry: WallpaperEntry, mimeType: String?): Int {
        if (entry.bundled || mimeType !in EXIF_TYPES) return ExifInterface.ORIENTATION_NORMAL
        return runCatching {
            open(entry).use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    }

    private fun uprightMatrix(orientation: Int) = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(-90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
        }
    }

    /** Decodes with the largest power-of-two subsampling that still covers [w] x [h], then crops. */
    private fun decodeCover(entry: WallpaperEntry, w: Int, h: Int): Bitmap? {
        val bounds = bounds(entry)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val orientation = orientation(entry, bounds.outMimeType)
        val sideways = orientation in ExifInterface.ORIENTATION_TRANSPOSE..ExifInterface.ORIENTATION_ROTATE_270
        val sw = if (sideways) bounds.outHeight else bounds.outWidth
        val sh = if (sideways) bounds.outWidth else bounds.outHeight
        var sample = 1
        while (sw / (sample * 2) >= w && sh / (sample * 2) >= h) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
        }
        val decoded = open(entry).use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        return coverCrop(decoded, w, h, uprightMatrix(orientation))
    }

    private fun coverCrop(src: Bitmap, w: Int, h: Int, upright: Matrix = Matrix()): Bitmap {
        if (upright.isIdentity && src.width == w && src.height == h) return src
        val area = RectF(0f, 0f, src.width.toFloat(), src.height.toFloat()).also { upright.mapRect(it) }
        val scale = max(w / area.width(), h / area.height())
        val dx = (w - area.width() * scale) / 2f
        val dy = (h - area.height() * scale) / 2f
        // Photos stay marked opaque, so the GPU can draw them full-screen without blending.
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888, src.hasAlpha())
        val m = Matrix(upright).apply { postTranslate(-area.left, -area.top); postScale(scale, scale); postTranslate(dx, dy) }
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        src.recycle()
        return out
    }

    private class Stats(val tint: Int, val topLuma: Float, val bottomLuma: Float)

    private fun backdropFor(entry: WallpaperEntry, w: Int, h: Int): Pair<Bitmap, Stats> {
        val bw = max(16, w / 8)
        val bh = max(9, h / 8)
        val small = decodeCover(entry, bw, bh) ?: Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val px = IntArray(bw * bh)
        small.getPixels(px, 0, bw, 0, 0, bw, bh)
        val (tint, _) = ImageMath.regionStats(px, bw, bh, 0.3f, 0.08f, 0.7f, 0.45f)
        val (_, topLuma) = ImageMath.regionStats(px, bw, bh, 0f, 0f, 1f, 0.25f)
        val (_, bottomLuma) = ImageMath.regionStats(px, bw, bh, 0f, 0.6f, 1f, 1f)
        ImageMath.blur(px, bw, bh, radius = max(2, bw / 60))
        small.setPixels(px, 0, bw, 0, 0, bw, bh)
        val stats = Stats(tint, topLuma, bottomLuma)
        bakeScrims(small, stats)
        small.prepareToDraw()
        return small to stats
    }

    /** Soft dark gradients at the top (date line) and bottom (dock), scaled by scene brightness. */
    private fun bakeScrims(bitmap: Bitmap, stats: Stats) {
        val canvas = Canvas(bitmap)
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val paint = Paint(Paint.DITHER_FLAG)
        val top = scrimAlpha(stats.topLuma, 0.08f, 0.30f)
        paint.shader = android.graphics.LinearGradient(
            0f, 0f, 0f, h * 0.26f, android.graphics.Color.argb((top * 255).toInt(), 0, 0, 0), 0,
            android.graphics.Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h * 0.26f, paint)
        val bottom = scrimAlpha(stats.bottomLuma, 0.12f, 0.42f)
        paint.shader = android.graphics.LinearGradient(
            0f, h * 0.55f, 0f, h, 0, android.graphics.Color.argb((bottom * 255).toInt(), 0, 0, 0),
            android.graphics.Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, h * 0.55f, w, h, paint)
    }

    private fun scrimAlpha(luma: Float, min: Float, max: Float) =
        (min + (luma - 0.35f).coerceAtLeast(0f) * 0.75f).coerceIn(min, max)

    private fun maskFor(entry: WallpaperEntry, w: Int, h: Int): Bitmap? = when (val s = entry.source) {
        is WallpaperSource.Asset -> s.mask?.let { assetMask(it, w, h) }
        is WallpaperSource.UserFile -> userMask(entry, s.file, w, h)
    }

    private fun assetMask(path: String, w: Int, h: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val argb = context.assets.open("wallpapers/$path").use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return null
        val sized = coverCrop(argb, w, h)
        val alpha = sized.extractAlpha()
        sized.recycle()
        alpha.prepareToDraw()
        return alpha
    }

    /** Skylines for imported images are computed once and cached as text (resolution independent). */
    private fun userMask(entry: WallpaperEntry, file: File, w: Int, h: Int): Bitmap? {
        val cache = File(skylineDir, sha1("${file.path}|${file.lastModified()}|v3") + ".txt")
        val skyline: FloatArray? = if (cache.exists()) {
            cache.readText().takeIf { it != NONE }?.split(',')?.mapNotNull { it.toFloatOrNull() }?.toFloatArray()
        } else {
            val medium = decodeCover(entry, 640, (640f * h / w).roundToInt())
            val computed = medium?.let { SkylineMaskGenerator.compute(it).also { _ -> it.recycle() } }
            runCatching { cache.writeText(computed?.joinToString(",") ?: NONE) }
            computed
        }
        return skyline?.takeIf { it.isNotEmpty() }?.let { SkylineMaskGenerator.render(it, w, h) }
    }

    private fun sha1(s: String) =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).toHexString()

    companion object {
        private const val TAG = "AmbientWallpapers"
        private const val NONE = "none"
        private val EXIF_TYPES = setOf("image/jpeg", "image/png", "image/webp")
    }
}
