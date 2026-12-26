package com.ambient.launcher.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ambient.launcher.apps.AppEntry
import com.ambient.launcher.media.NowPlaying
import com.ambient.launcher.ui.components.PauseIcon
import com.ambient.launcher.ui.components.tvClickable
import com.ambient.launcher.ui.theme.AmbientColors
import com.ambient.launcher.ui.theme.AmbientMotion
import com.ambient.launcher.ui.theme.AmbientType

/**
 * What Spotify is playing, as the end of the date line. It has no surface of its own until focused
 * (the highlight is drawn around it, so it adds no spacing). Select opens Spotify; holding select
 * plays or pauses, with a hint above since the clock is below.
 */
@Composable
fun NowPlayingInline(
    item: NowPlaying,
    app: AppEntry?,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    modifier: Modifier = Modifier,
    textMaxWidth: Dp = NowPlayingLayout.textMaxWidth,
) {
    var focused by remember { mutableStateOf(false) }
    val focus by animateFloatAsState(if (focused) 1f else 0f, tween(AmbientMotion.FOCUS_MS), label = "playingFocus")
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        NowPlayingLine(
            item,
            app,
            Modifier
                .height(NowPlayingLayout.height)
                .drawBehind {
                    if (focus <= 0f) return@drawBehind
                    val r = CornerRadius(NowPlayingLayout.corner.toPx())
                    val out = NowPlayingLayout.outset.toPx()
                    val topLeft = Offset(-out, 0f)
                    val area = Size(size.width + 2 * out, size.height)
                    drawRoundRect(AmbientColors.glassTint, topLeft, area, r, alpha = focus)
                    drawRoundRect(AmbientColors.ring.copy(alpha = focus * 0.9f), topLeft, area, r, style = Stroke(2.dp.toPx()))
                }
                .onFocusChanged { focused = it.isFocused }
                .tvClickable(onClick = onOpen, onLongClick = onPlayPause),
            coverSize = 22.dp,
            coverCorner = 4.dp,
            gap = 8.dp,
            textMaxWidth = textMaxWidth,
            showPaused = !item.playing,
        )
        BasicText(
            if (item.playing) "Hold to pause" else "Hold to play",
            style = AmbientType.cardSubtitle,
            maxLines = 1,
            modifier = Modifier
                .wrapContentWidth(unbounded = true)
                .offset(y = -NowPlayingLayout.hintRise)
                .graphicsLayer { alpha = focus },
        )
    }
}

object NowPlayingLayout {
    /** Height of the whole date line; its top keeps the text where the date sat on its own. */
    val height = 33.dp
    val top = 45.dp
    val corner = 8.dp
    /** How far the focus highlight reaches past each side of the content. */
    val outset = 8.dp
    val hintRise = 17.dp
    val textMaxWidth = 360.dp
}

/** Cover, title and artist on one line: the screensaver's line under the clock, and the corner. */
@Composable
fun NowPlayingLine(
    item: NowPlaying,
    app: AppEntry?,
    modifier: Modifier = Modifier,
    coverSize: Dp = 36.dp,
    coverCorner: Dp = 7.dp,
    gap: Dp = 12.dp,
    textMaxWidth: Dp = 560.dp,
    showPaused: Boolean = false,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Cover(item, app, coverSize, RoundedCornerShape(coverCorner))
        Spacer(Modifier.width(gap))
        if (showPaused) {
            PauseIcon(
                Modifier.size(13.dp).semantics { contentDescription = "Paused" },
                AmbientColors.textSecondary,
            )
            Spacer(Modifier.width(6.dp))
        }
        BasicText(
            if (item.artist.isEmpty()) item.title else "${item.title}  ·  ${item.artist}",
            style = AmbientType.dateRegular,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = textMaxWidth),
        )
    }
}

@Composable
private fun Cover(item: NowPlaying, app: AppEntry?, size: Dp, shape: Shape) {
    Box(
        Modifier.size(size).clip(shape).background(Color(0x22FFFFFF)),
        contentAlignment = Alignment.Center,
    ) {
        val art = item.artwork
        if (art != null) {
            Image(art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else if (app != null) {
            Box(Modifier.size(size * 0.5f)) { AppArtwork(app) }
        }
    }
}
