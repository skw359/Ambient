package com.ambient.launcher.ui.components

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ambient.launcher.data.GlassStyle
import com.ambient.launcher.wallpaper.LoadedWallpaper
import kotlin.math.roundToInt

/**
 * Shared wallpaper state for the wallpaper layer and every glass surface. A crossfade between
 * wallpapers is a single float animation read only in draw, so it never recomposes the UI.
 */
@Stable
class Backdrop {
    var current: LoadedWallpaper? by mutableStateOf(null)
    var previous: LoadedWallpaper? by mutableStateOf(null)
    /** 0..1 progress of the crossfade from [previous] to [current]. */
    var progress by mutableFloatStateOf(1f)
    var style by mutableStateOf(GlassStyle.BLUR)
}

/**
 * Frosted-glass surface: draws the pre-blurred wallpaper (computed once per wallpaper) aligned to
 * the window, then a tint and a hairline border. This avoids per-frame RenderEffect blur, which
 * is expensive on the Mali-G31 class GPUs common in TV devices.
 */
fun Modifier.glass(
    backdrop: Backdrop,
    shape: Shape,
    tint: Color,
    border: Color = Color(0x1FFFFFFF),
    flatTint: Color = tint.copy(alpha = (tint.alpha + 0.25f).coerceAtMost(0.9f)),
): Modifier = this then GlassElement(backdrop, shape, tint, border, flatTint)

private data class GlassElement(
    val backdrop: Backdrop,
    val shape: Shape,
    val tint: Color,
    val border: Color,
    val flatTint: Color,
) : ModifierNodeElement<GlassNode>() {
    override fun create() = GlassNode(backdrop, shape, tint, border, flatTint)
    override fun update(node: GlassNode) {
        node.backdrop = backdrop
        node.shape = shape
        node.tint = tint
        node.border = border
        node.flatTint = flatTint
        node.invalidateDraw()
    }
}

private class GlassNode(
    var backdrop: Backdrop,
    var shape: Shape,
    var tint: Color,
    var border: Color,
    var flatTint: Color,
) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
    private var offset = Offset.Zero
    private var rootSize = IntSize.Zero
    private var cachedSize = Size.Unspecified
    private var cachedPath: Path? = null
    private var cachedOutline: Outline? = null

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val o = coordinates.positionInRoot()
        val r = coordinates.findRootCoordinates().size
        if (o != offset || r != rootSize) {
            offset = o
            rootSize = r
            invalidateDraw()
        }
    }

    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
    private val matrix = android.graphics.Matrix()
    private val shaders = HashMap<ImageBitmap, android.graphics.BitmapShader>(4)

    override fun ContentDrawScope.draw() {
        if (size != cachedSize) {
            cachedSize = size
            val outline = shape.createOutline(size, layoutDirection, this)
            cachedOutline = outline
            cachedPath = Path().apply { addOutline(outline) }
        }
        drawIntoCanvas { c ->
            val canvas = c.nativeCanvas
            if (backdrop.style == GlassStyle.BLUR && rootSize != IntSize.Zero) {
                val p = backdrop.progress
                val prev = backdrop.previous
                val cur = backdrop.current
                if (prev != null && p < 1f) fillWithBackdrop(canvas, prev.backdrop, 1f)
                if (cur != null) fillWithBackdrop(canvas, cur.backdrop, if (prev != null) p else 1f)
                // Drop shaders for wallpapers that are no longer shown.
                shaders.keys.retainAll(setOfNotNull(prev?.backdrop, cur?.backdrop))
                fill(canvas, tint)
            } else {
                fill(canvas, flatTint)
            }
        }
        drawPath(cachedPath!!, border, style = Stroke(width = 1.dp.toPx()))
        drawContent()
    }

    /** Draws the shape filled with the blurred wallpaper, mapped to window coordinates. */
    private fun DrawScope.fillWithBackdrop(canvas: android.graphics.Canvas, image: ImageBitmap, alpha: Float) {
        if (alpha <= 0f) return
        val shader = shaders.getOrPut(image) {
            android.graphics.BitmapShader(image.asAndroidBitmap(), android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
        }
        matrix.setScale(rootSize.width.toFloat() / image.width, rootSize.height.toFloat() / image.height)
        matrix.postTranslate(-offset.x, -offset.y)
        shader.setLocalMatrix(matrix)
        paint.shader = shader
        paint.color = android.graphics.Color.BLACK
        paint.alpha = (alpha * 255).roundToInt()
        fillShape(canvas)
        paint.shader = null
    }

    private fun DrawScope.fill(canvas: android.graphics.Canvas, color: Color) {
        paint.shader = null
        paint.color = color.toArgb()
        fillShape(canvas)
    }

    /** Rounded rectangles are drawn directly (no clip mask); other shapes fall back to a path. */
    private fun DrawScope.fillShape(canvas: android.graphics.Canvas) {
        when (val o = cachedOutline) {
            is Outline.Rounded -> {
                val r = o.roundRect
                canvas.drawRoundRect(0f, 0f, size.width, size.height, r.topLeftCornerRadius.x, r.topLeftCornerRadius.y, paint)
            }
            is Outline.Rectangle -> canvas.drawRect(0f, 0f, size.width, size.height, paint)
            else -> canvas.drawPath(cachedPath!!.asAndroidPath(), paint)
        }
    }
}
