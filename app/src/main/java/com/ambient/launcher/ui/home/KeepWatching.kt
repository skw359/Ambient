package com.ambient.launcher.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ambient.launcher.apps.AppEntry
import com.ambient.launcher.media.WatchNextItem
import com.ambient.launcher.ui.LocalGraph
import com.ambient.launcher.ui.components.Backdrop
import com.ambient.launcher.ui.components.glass
import com.ambient.launcher.ui.components.tvClickable
import com.ambient.launcher.ui.theme.AmbientColors
import com.ambient.launcher.ui.theme.AmbientMotion
import com.ambient.launcher.ui.theme.AmbientType

object CardLayout {
    val width = 258.dp
    val height = 72.dp
    val gap = 12.dp
    val corner = 14.dp
    val thumbW = 84.dp
    val thumbH = 48.dp
}

/** "Keep watching" row built only from Watch Next entries apps actually published. */
@Composable
fun KeepWatchingRow(
    items: List<WatchNextItem>,
    appsByPackage: Map<String, AppEntry>,
    backdrop: Backdrop,
    onOpen: (WatchNextItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        BasicText("Keep watching", style = AmbientType.sectionLabel)
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.focusRestorer().focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(CardLayout.gap),
        ) {
            items.take(3).forEach { item ->
                WatchCard(item, appsByPackage[item.packageName], backdrop, onClick = { onOpen(item) })
            }
        }
    }
}

@Composable
private fun WatchCard(item: WatchNextItem, app: AppEntry?, backdrop: Backdrop, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.04f else 1f, tween(AmbientMotion.FOCUS_MS, easing = AmbientMotion.focusEasing), label = "cardScale")
    val ring by animateFloatAsState(if (focused) 1f else 0f, tween(AmbientMotion.FOCUS_MS), label = "cardRing")
    val shape = RoundedCornerShape(CardLayout.corner)
    Box(
        Modifier
            .size(CardLayout.width, CardLayout.height)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .glass(backdrop, shape, tint = AmbientColors.glassTint)
            .drawWithContent {
                drawContent()
                if (ring > 0f) {
                    val r = CardLayout.corner.toPx()
                    drawRoundRect(AmbientColors.ring.copy(alpha = ring * 0.9f), cornerRadius = CornerRadius(r, r), style = Stroke(2.dp.toPx()))
                }
            }
            .onFocusChanged { focused = it.isFocused }
            .tvClickable(onClick = onClick),
    ) {
        Row(Modifier.padding(7.dp).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            Thumbnail(item, app)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.fillMaxWidth().padding(end = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (app != null) {
                        Box(Modifier.size(12.dp)) { AppArtwork(app) }
                        Spacer(Modifier.width(5.dp))
                    }
                    BasicText(
                        (app?.label ?: item.packageName).uppercase(),
                        style = AmbientType.provider, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(2.dp))
                BasicText(item.title, style = AmbientType.cardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (item.subtitle.isNotEmpty()) {
                    BasicText(item.subtitle, style = AmbientType.cardSubtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                item.progress?.let { p ->
                    Spacer(Modifier.height(5.dp))
                    ProgressBar(p)
                }
            }
        }
    }
}

@Composable
private fun Thumbnail(item: WatchNextItem, app: AppEntry?) {
    val repo = LocalGraph.current.watchNext
    val targetPx = with(LocalDensity.current) { (CardLayout.thumbW * 2).roundToPx() }
    val image: ImageBitmap? by produceState<ImageBitmap?>(null, item.imageUri) { value = repo.image(item, targetPx) }
    WatchArtwork(image, app, RoundedCornerShape(7.dp), 26.dp, Modifier.size(CardLayout.thumbW, CardLayout.thumbH))
}

@Composable
internal fun WatchArtwork(image: ImageBitmap?, app: AppEntry?, shape: Shape, iconSize: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF4A4A6A), Color(0xFF6E7FA6)))),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().fillMaxHeight())
        } else if (app != null) {
            Box(Modifier.size(iconSize)) { AppArtwork(app) }
        }
    }
}

@Composable
internal fun ProgressBar(progress: Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(2.5.dp)
            .background(Color(0x40FFFFFF), RoundedCornerShape(50)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0.02f, 1f))
                .height(2.5.dp)
                .background(Color(0xF2FFFFFF), RoundedCornerShape(50)),
        )
    }
}
