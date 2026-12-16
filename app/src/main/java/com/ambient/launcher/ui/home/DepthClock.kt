package com.ambient.launcher.ui.home

import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.ambient.launcher.data.FontChoice
import com.ambient.launcher.ui.theme.AmbientFonts
import com.ambient.launcher.ui.components.Backdrop

/** Clock geometry on the 960 x 540 dp canvas, measured from the reference screenshots. */
object ClockLayout {
    const val CAP_TOP = 87f
    const val CAP_HEIGHT = 159f
    /**
     * The offscreen layer only covers this box, keeping the masked composite cheap. It is tall
     * enough for the screensaver position (clock moved down to the screen centre, plus drift).
     */
    const val BOX_LEFT = 160f
    const val BOX_TOP = 66f
    const val BOX_WIDTH = 640f
    const val BOX_HEIGHT = 200f + ScreensaverLayout.CENTER_SHIFT + 24f
}

/**
 * The large clock, drawn between the wallpaper and its foreground: digits are rendered into an
 * offscreen layer, then the wallpaper's precomputed foreground mask is subtracted (DstOut), so
 * mountains, trees and buildings appear in front of the time.
 *
 * Only this layer is invalidated when the minute changes; the cost per frame otherwise is a single
 * cached texture draw.
 */
@Composable
fun DepthClock(
    time: State<String>,
    backdrop: Backdrop,
    depthEnabled: Boolean,
    font: FontChoice,
    motion: HomeMotion,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val typeface = remember(font) {
        runCatching { context.resources.getFont(AmbientFonts.clockRes(font)) }.getOrDefault(Typeface.DEFAULT)
    }
    // Montserrat has generous side bearings and round punctuation; Roboto Flex is condensed.
    val round = font == FontChoice.MONTSERRAT
    Spacer(
        modifier
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                alpha = motion.textAlpha
            }
            .drawWithCache {
                val unit = size.width / ClockLayout.BOX_WIDTH // px per dp on the canvas
                val capTop = (ClockLayout.CAP_TOP - ClockLayout.BOX_TOP) * unit
                val cap = ClockLayout.CAP_HEIGHT * unit
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    this.typeface = typeface
                    textSize = 100f
                    fontFeatureSettings = "'tnum' 1, 'lnum' 1"
                }
                val bounds = Rect()
                paint.getTextBounds("0123456789", 0, 10, bounds)
                paint.textSize = 100f * cap / bounds.height().coerceAtLeast(1)
                val digitAdvance = paint.measureText("0")
                val tracking = if (round) 0f else cap * 0.035f
                val dot = if (round) cap * 0.14f else cap * 0.15f
                val colonCell = dot + if (round) cap * 0.16f else cap * 0.2f
                val baseline = capTop + cap
                val offsetPx = IntOffset((-ClockLayout.BOX_LEFT * unit).toInt(), (-ClockLayout.BOX_TOP * unit).toInt())
                // Rebuilt only when the wallpaper changes them, not on every frame of an animation.
                var shadedFor: Color? = null
                var shadowFor = -1f
                onDrawBehind {
                    val text = time.value
                    val current = backdrop.current
                    val tint = current?.clockTint ?: Color(0xFFB8C4D6)
                    val bright = current?.topLuma ?: 0.4f
                    val width = text.sumOf { (if (it == ':') colonCell else digitAdvance).toDouble() }.toFloat() +
                        tracking * (text.length - 1)
                    // Wide faces (e.g. Montserrat) shrink to at most 76% of the clock box's width, scaled from the top centre.
                    val fit = (size.width * 0.76f / width).coerceAtMost(1f)
                    var x = (size.width - width) / 2f
                    // Bright, slightly translucent at the top; the sky shows through towards the base.
                    if (shadedFor != tint) {
                        shadedFor = tint
                        val bottomColor = lerp(Color.White, tint, 0.3f)
                        paint.shader = LinearGradient(
                            0f, capTop, 0f, baseline,
                            intArrayOf(
                                Color.White.copy(alpha = 1f).toArgb(),
                                Color.White.copy(alpha = 0.95f).toArgb(),
                                bottomColor.copy(alpha = 0.55f).toArgb(),
                            ),
                            floatArrayOf(0f, 0.45f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                    }
                    // A faint shadow only where the sky is bright enough to wash out white digits.
                    val shadowAlpha = ((bright - 0.45f) * 0.5f).coerceIn(0f, 0.16f)
                    if (shadowFor != shadowAlpha) {
                        shadowFor = shadowAlpha
                        if (shadowAlpha > 0f) {
                            paint.setShadowLayer(cap * 0.09f, 0f, cap * 0.01f, Color.Black.copy(alpha = shadowAlpha).toArgb())
                        } else {
                            paint.clearShadowLayer()
                        }
                    }
                    // Screensaver: the digits move (not the layer), so the mask stays aligned with the
                    // wallpaper; the depth effect fades out because a centred clock would mostly
                    // sit behind the scenery.
                    val ss = motion.progress
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.save()
                        if (ss > 0f) {
                            canvas.nativeCanvas.translate(
                                ss * motion.driftX * unit,
                                ss * (ScreensaverLayout.CENTER_SHIFT + motion.driftY) * unit,
                            )
                        }
                        if (fit < 1f) canvas.nativeCanvas.scale(fit, fit, size.width / 2f, capTop)
                        for (ch in text) {
                            if (ch == ':') {
                                val left = x + (colonCell - dot) / 2f
                                val r = if (round) dot / 2f else dot * 0.2f
                                canvas.nativeCanvas.drawRoundRect(left, capTop + cap * 0.30f, left + dot, capTop + cap * 0.30f + dot, r, r, paint)
                                canvas.nativeCanvas.drawRoundRect(left, baseline - dot * 1.05f, left + dot, baseline - dot * 0.05f, r, r, paint)
                                x += colonCell + tracking
                            } else {
                                val glyph = ch.toString()
                                val w = paint.measureText(glyph)
                                canvas.nativeCanvas.drawText(glyph, x + (digitAdvance - w) / 2f, baseline, paint)
                                x += digitAdvance + tracking
                            }
                        }
                        canvas.nativeCanvas.restore()
                    }
                    if (depthEnabled && ss < 1f) {
                        val prev = backdrop.previous
                        val p = backdrop.progress
                        val keep = 1f - ss
                        if (prev != null && p < 1f) prev.mask?.let { subtractMask(it, offsetPx, (1f - p) * keep) }
                        current?.mask?.let { subtractMask(it, offsetPx, (if (prev != null) p else 1f) * keep) }
                    }
                }
            },
    )
}

private fun DrawScope.subtractMask(mask: ImageBitmap, offset: IntOffset, alpha: Float) {
    if (alpha <= 0f) return
    drawImage(
        image = mask,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(mask.width, mask.height),
        dstOffset = offset,
        dstSize = IntSize(mask.width, mask.height),
        alpha = alpha,
        blendMode = BlendMode.DstOut,
        filterQuality = FilterQuality.Low,
    )
}

