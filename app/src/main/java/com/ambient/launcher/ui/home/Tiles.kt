package com.ambient.launcher.ui.home

import android.graphics.BlurMaskFilter
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ambient.launcher.apps.AppEntry
import com.ambient.launcher.apps.TILE_CORNER_FRACTION
import com.ambient.launcher.apps.WIDE_TILE_ASPECT
import com.ambient.launcher.apps.WIDE_TILE_CORNER_FRACTION
import kotlin.math.roundToInt
import com.ambient.launcher.ui.LocalGraph
import com.ambient.launcher.ui.components.tvClickable
import com.ambient.launcher.ui.theme.AmbientColors
import com.ambient.launcher.ui.theme.AmbientMotion
import com.ambient.launcher.ui.theme.AmbientType

/** Square tiles are rendered once at this size (dp) and drawn scaled; covers menu and small-icon sizes. */
private val TILE_RENDER_SIZE = 72.dp

/** Wide tiles are rendered once, 80 dp tall: above the largest size they are drawn at (a 56 dp tile scaled to about 67 dp while lifted). */
private val WIDE_RENDER_HEIGHT = 80.dp

/** How a focused tile is marked. */
enum class FocusStyle {
    /** A white ring just outside the tile. */
    RING,
    /** A soft drop shadow under the raised tile (the dock's tvOS-like look). */
    SHADOW,
}

/**
 * A focusable tile with the launcher's focus treatment: a short scale-up and either a white ring
 * just outside the tile or a soft shadow beneath it ([FocusStyle]). Neither changes layout, so
 * neighbours never move. [size] is the height; [aspect] widens the tile (1 = square).
 *
 * While [lifted] (reorder mode) the tile rises and gets an amber ring in either style.
 *
 * Focus changes start an animation from the focus callback and are read only in the layer and draw
 * phases, so moving focus never recomposes tiles (important on low-end TV CPUs).
 */
@Composable
fun FocusTile(
    size: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    lifted: Boolean = false,
    focusScale: Float = 1.1f,
    focusRise: Dp = 0.dp,
    aspect: Float = 1f,
    cornerFraction: Float = TILE_CORNER_FRACTION,
    focusStyle: FocusStyle = FocusStyle.RING,
    onFocusChange: (Boolean) -> Unit = {},
    onPositioned: ((LayoutCoordinates) -> Unit)? = null,
    label: String? = null,
    labelOverhang: Dp = 24.dp,
    labelAlpha: () -> Float = { 1f },
    content: @Composable () -> Unit,
) {
    val focus = remember { Animatable(0f) }
    val lift by animateFloatAsState(if (lifted) 1f else 0f, tween(AmbientMotion.FOCUS_MS), label = "tileLift")
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val liftPx = with(density) { 7.dp.toPx() }
    val risePx = with(density) { focusRise.toPx() }
    val shadowPaint = remember { if (focusStyle == FocusStyle.SHADOW) ShadowPaint() else null }
    // The name is measured once here and only drawn (faded with focus) below the tile, so it takes
    // no layout space and focus changes never re-measure it.
    val measurer = rememberTextMeasurer()
    val labelStyle = AmbientType.tileLabel.copy(color = AmbientColors.textPrimary)
    val labelLayout = remember(label, labelStyle, density, size, aspect, labelOverhang) {
        label?.let {
            val maxW = with(density) { (size * aspect + labelOverhang).roundToPx() }
            measurer.measure(it, labelStyle, overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = maxW))
        }
    }
    Box(
        modifier
            .size(size * aspect, size)
            .graphicsLayer {
                val s = 1f + (focusScale - 1f) * focus.value + 0.08f * lift
                scaleX = s
                scaleY = s
                translationY = -lift * liftPx - focus.value * risePx
            }
            .drawWithContent {
                val ring = if (focusStyle == FocusStyle.RING) focus.value else focus.value * lift
                shadowPaint?.draw(this, focus.value, cornerFraction)
                drawContent()
                if (labelLayout != null) {
                    val a = focus.value * labelAlpha()
                    if (a > 0.01f) {
                        drawText(
                            labelLayout,
                            topLeft = Offset((this.size.width - labelLayout.size.width) / 2f, this.size.height + 5.dp.toPx()),
                            alpha = a,
                        )
                    }
                }
                if (ring > 0.01f) {
                    val gap = 3.dp.toPx()
                    val stroke = 2.dp.toPx()
                    val r = this.size.minDimension * cornerFraction + gap
                    drawRoundRect(
                        color = (if (lift > 0.5f) Color(0xFFFFD58A) else AmbientColors.ring).copy(alpha = ring * 0.92f),
                        topLeft = Offset(-gap, -gap),
                        size = Size(this.size.width + 2 * gap, this.size.height + 2 * gap),
                        cornerRadius = CornerRadius(r, r),
                        style = Stroke(stroke),
                    )
                }
            }
            .then(if (onPositioned != null) Modifier.onGloballyPositioned(onPositioned) else Modifier)
            .onFocusChanged {
                val target = if (it.isFocused) 1f else 0f
                if (focus.targetValue != target) {
                    scope.launch { focus.animateTo(target, tween(AmbientMotion.FOCUS_MS, easing = AmbientMotion.focusEasing)) }
                    onFocusChange(it.isFocused)
                }
            }
            .tvClickable(onLongClick = onLongClick, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * Soft shadow under a focused tile: a blurred rounded rectangle, slightly narrower than the tile
 * and dropped below it, faded in with focus. Blur mask filters need hardware support from API 28;
 * older devices skip the shadow and keep the scale-up.
 */
private class ShadowPaint {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK }
    private var blurFor = -1f

    fun draw(scope: DrawScope, amount: Float, cornerFraction: Float) {
        if (amount < 0.01f || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val w = scope.size.width
        val h = scope.size.height
        if (blurFor != h) {
            blurFor = h
            paint.maskFilter = BlurMaskFilter(h * 0.16f, BlurMaskFilter.Blur.NORMAL)
        }
        paint.alpha = (amount * 0.42f * 255).roundToInt()
        val insetX = w * 0.05f
        val dy = h * 0.13f
        val r = h * cornerFraction
        scope.drawIntoCanvas {
            it.nativeCanvas.drawRoundRect(insetX, dy + h * 0.04f, w - insetX, h + dy, r, r, paint)
        }
    }
}

/**
 * The app's rendered tile artwork (banner, adaptive icon or legacy icon), loaded asynchronously.
 * [wide] renders the 16:9 banner tile used by the dock instead of the square one.
 */
@Composable
fun AppArtwork(entry: AppEntry, modifier: Modifier = Modifier, wide: Boolean = false) {
    val icons = LocalGraph.current.icons
    val density = LocalDensity.current
    val w: Int
    val h: Int
    if (wide) {
        h = wideRenderHeight(density)
        w = wideRenderWidth(h)
    } else {
        w = with(density) { TILE_RENDER_SIZE.roundToPx() }
        h = 0
    }
    val bitmap by produceState(icons.peek(entry, w, h), entry.key, entry.versionStamp, w, h) {
        if (value == null) value = icons.get(entry, w, h)
    }
    val b = bitmap
    if (b != null) {
        Image(b, contentDescription = entry.label, modifier = modifier.fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.Medium)
    } else {
        val corner = if (wide) WIDE_TILE_CORNER_FRACTION else TILE_CORNER_FRACTION
        Box(modifier.fillMaxSize().background(Color(0x33FFFFFF), cornerShape(corner, wide)))
    }
}

private fun wideRenderHeight(density: Density) = with(density) { WIDE_RENDER_HEIGHT.roundToPx() }
private fun wideRenderWidth(height: Int) = (height * WIDE_TILE_ASPECT).roundToInt()

/**
 * Loads the wide artwork of [entries] into the icon cache, one at a time, once the home screen has
 * settled. The apps grid then opens with its tiles ready instead of decoding them mid-animation.
 */
@Composable
fun PreloadWideArtwork(entries: List<AppEntry>) {
    val icons = LocalGraph.current.icons
    val density = LocalDensity.current
    LaunchedEffect(entries, density) {
        delay(PRELOAD_DELAY_MS)
        val h = wideRenderHeight(density)
        entries.forEach { icons.get(it, wideRenderWidth(h), h) }
    }
}

private const val PRELOAD_DELAY_MS = 2_000L

/** Rounded shape whose radius is a fraction of the height (wide) or of the side (square). */
private fun cornerShape(fraction: Float, wide: Boolean): Shape =
    if (!wide) RoundedCornerShape(percent = (fraction * 100).toInt())
    else GenericShape { s, _ ->
        val r = s.height * fraction
        addRoundRect(RoundRect(0f, 0f, s.width, s.height, CornerRadius(r, r)))
    }

/** Window-space bounds of a tile, for the "scale up from tile" app launch animation. */
fun LayoutCoordinates.windowRect(): android.graphics.Rect {
    val b = boundsInWindow()
    return android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
}

@Composable
fun UtilityTile(size: Dp, cornerFraction: Float = TILE_CORNER_FRACTION, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(size)
            .background(AmbientColors.utilityTile, RoundedCornerShape(percent = (cornerFraction * 100).toInt())),
        contentAlignment = Alignment.Center,
    ) { content() }
}
