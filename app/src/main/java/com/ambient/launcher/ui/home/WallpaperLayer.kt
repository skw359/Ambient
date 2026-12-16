package com.ambient.launcher.ui.home

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.ambient.launcher.ui.components.Backdrop
import com.ambient.launcher.wallpaper.LoadedWallpaper

/**
 * Full-screen wallpaper with a crossfade. Legibility scrims are already baked into the image by
 * [com.ambient.launcher.wallpaper.WallpaperLoader]. Everything is read in the draw phase, so
 * transitions never recompose. While [covered], something opaque hides all of it and it isn't drawn.
 */
@Composable
fun WallpaperLayer(backdrop: Backdrop, covered: () -> Boolean, modifier: Modifier = Modifier) {
    Spacer(
        modifier.drawBehind {
            if (covered()) return@drawBehind
            val current = backdrop.current
            val previous = backdrop.previous
            val p = backdrop.progress
            if (current == null) {
                drawRect(Color.Black)
                return@drawBehind
            }
            if (previous != null && p < 1f) {
                drawWallpaper(previous, 1f)
                drawWallpaper(current, p)
            } else {
                drawWallpaper(current, 1f)
            }
        },
    )
}

private fun DrawScope.drawWallpaper(w: LoadedWallpaper, alpha: Float) {
    drawImage(
        image = w.image,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(w.image.width, w.image.height),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        alpha = alpha,
        filterQuality = FilterQuality.Low,
    )
}
