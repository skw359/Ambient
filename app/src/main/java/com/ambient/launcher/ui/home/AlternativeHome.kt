package com.ambient.launcher.ui.home

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ambient.launcher.apps.AppEntry
import com.ambient.launcher.apps.TILE_CORNER_FRACTION
import com.ambient.launcher.media.WatchNextItem
import com.ambient.launcher.ui.LocalGraph
import com.ambient.launcher.ui.components.Backdrop
import com.ambient.launcher.ui.components.glass
import com.ambient.launcher.ui.theme.AmbientColors
import com.ambient.launcher.ui.theme.AmbientMotion
import com.ambient.launcher.ui.theme.AmbientType
import com.ambient.launcher.ui.theme.CANVAS_WIDTH_DP
import kotlinx.coroutines.launch
import kotlin.math.floor

object AlternativeLayout {
    val sideMargin = 42.dp
    val topMargin = 43.dp
    val barHeight = 36.dp
    val actionGap = 14.dp
    const val DETAILS_FRACTION = 0.35f
    const val POSTER_ASPECT = 2f / 3f
    const val POSTER_CORNER_FRACTION = 0.12f
    const val POSTER_FOCUS_SCALE = 1.06f
    val posterHeight = 174.dp
    val posterGap = 18.dp
    val posterEndPadding: Dp
        get() {
            val pitch = posterHeight * POSTER_ASPECT + posterGap
            val row = CANVAS_WIDTH_DP.dp * (1f - DETAILS_FRACTION)
            return row - pitch * floor((row - sideMargin) / pitch)
        }
}

class QuickAction(val label: String, val icon: @Composable (Modifier) -> Unit, val onClick: () -> Unit)

@Composable
fun AlternativeHome(
    watchItems: List<WatchNextItem>,
    appsByPackage: Map<String, AppEntry>,
    quickActions: List<QuickAction>,
    backdrop: Backdrop,
    focus: AlternativeFocus,
    focusable: () -> Boolean,
    visibility: () -> Float,
    dockHeight: Dp,
    onDock: () -> Unit,
    onOpen: (WatchNextItem) -> Unit,
    status: @Composable () -> Unit,
    nowPlaying: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val watching = watchItems.isNotEmpty()
    var selectedId by remember { mutableStateOf<Long?>(null) }
    val selected = watchItems.firstOrNull { it.id == selectedId } ?: watchItems.firstOrNull()
    val fade = Modifier.graphicsLayer { alpha = visibility() }

    Box(
        modifier
            .focusProperties { onEnter = { if (!focusable() || requestedFocusDirection.isHorizontal()) cancelFocusChange() } }
            .focusGroup(),
    ) {
        if (watching) Spacer(Modifier.fillMaxSize().then(fade).detailsScrim(backdrop))
        Column(Modifier.fillMaxSize().padding(bottom = dockHeight)) {
            TopRow(
                status = status,
                nowPlaying = nowPlaying,
                actions = quickActions,
                backdrop = backdrop,
                modifier = fade
                    .verticalKeys(onDown = { if (watching) focus.watching.requestFocus() else onDock() })
                    .keepHorizontalFocus(),
                focus = focus.quickActions,
            )
            Row(Modifier.weight(1f).fillMaxWidth().then(fade), verticalAlignment = Alignment.CenterVertically) {
                if (selected != null) {
                    WatchDetails(
                        selected,
                        appsByPackage,
                        Modifier
                            .fillMaxWidth(AlternativeLayout.DETAILS_FRACTION)
                            .padding(start = AlternativeLayout.sideMargin, end = 14.dp),
                    )
                    PosterRow(
                        items = watchItems,
                        appsByPackage = appsByPackage,
                        focus = focus.watching,
                        onFocused = { selectedId = it.id },
                        onOpen = onOpen,
                        modifier = Modifier
                            .weight(1f)
                            .verticalKeys(onUp = { focus.quickActions.requestFocus() }, onDown = onDock)
                            .keepHorizontalFocus(),
                    )
                }
            }
        }
    }
}

class AlternativeFocus {
    val quickActions = FocusRequester()
    val watching = FocusRequester()
}

private fun FocusDirection.isHorizontal() = this == FocusDirection.Left || this == FocusDirection.Right

@OptIn(ExperimentalFoundationApi::class)
private object ManualScroll : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
}

private fun Modifier.keepHorizontalFocus(): Modifier = this
    .focusProperties {
        onExit = { if (requestedFocusDirection.isHorizontal()) cancelFocusChange() }
    }
    .focusGroup()

internal fun Modifier.verticalKeys(onUp: (() -> Unit)? = null, onDown: (() -> Unit)? = null): Modifier = onPreviewKeyEvent { e ->
    val move = when (e.nativeKeyEvent.keyCode) {
        NativeKeyEvent.KEYCODE_DPAD_UP -> onUp
        NativeKeyEvent.KEYCODE_DPAD_DOWN -> onDown
        else -> null
    } ?: return@onPreviewKeyEvent false
    if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) move()
    true
}

private fun Modifier.detailsScrim(backdrop: Backdrop): Modifier = drawWithCache {
    val luma = backdrop.current?.let { (it.topLuma + it.bottomLuma) / 2f } ?: 0.4f
    val strength = (0.3f + (luma - 0.35f).coerceAtLeast(0f) * 0.75f).coerceAtMost(0.5f)
    val area = size.copy(width = size.width * 0.8f)
    val brush = Brush.horizontalGradient(
        0f to Color.Black.copy(alpha = strength),
        0.55f to Color.Black.copy(alpha = strength * 0.85f),
        1f to Color.Transparent,
        endX = area.width,
    )
    onDrawBehind { drawRect(brush, size = area) }
}

@Composable
private fun TopRow(
    status: @Composable () -> Unit,
    nowPlaying: (@Composable () -> Unit)?,
    actions: List<QuickAction>,
    backdrop: Backdrop,
    focus: FocusRequester,
    modifier: Modifier,
) {
    val last = remember { FocusRequester() }
    Row(
        modifier
            .fillMaxWidth()
            .padding(top = AlternativeLayout.topMargin)
            .padding(horizontal = AlternativeLayout.sideMargin)
            .height(AlternativeLayout.barHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        status()
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.focusRequester(focus).focusRestorer(last).focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(AlternativeLayout.actionGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (nowPlaying != null) Box(Modifier.padding(end = NowPlayingLayout.outset)) { nowPlaying() }
            actions.forEachIndexed { index, action ->
                key(action.label) {
                    FocusTile(
                        size = AlternativeLayout.barHeight,
                        modifier = if (index == actions.lastIndex) Modifier.focusRequester(last) else Modifier,
                        label = action.label,
                        labelOverhang = 60.dp,
                        onClick = action.onClick,
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .glass(
                                    backdrop,
                                    RoundedCornerShape(percent = (TILE_CORNER_FRACTION * 100).toInt()),
                                    tint = AmbientColors.glassTint,
                                )
                                .semantics { contentDescription = action.label },
                            contentAlignment = Alignment.Center,
                        ) { action.icon(Modifier.size(AlternativeLayout.barHeight * 0.5f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchDetails(item: WatchNextItem, appsByPackage: Map<String, AppEntry>, modifier: Modifier) {
    AnimatedContent(
        targetState = item,
        modifier = modifier,
        transitionSpec = {
            (fadeIn(tween(AmbientMotion.FADE_MS)) togetherWith fadeOut(tween(AmbientMotion.FOCUS_MS))).using(SizeTransform(clip = false))
        },
        contentAlignment = Alignment.CenterStart,
        contentKey = { it.id },
        label = "watchDetails",
    ) { shown ->
        val app = appsByPackage[shown.packageName]
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (app != null) {
                    Box(Modifier.size(14.dp)) { AppArtwork(app) }
                    Spacer(Modifier.width(6.dp))
                }
                BasicText(
                    listOf(app?.label ?: shown.packageName, shown.subtitle).filter { it.isNotEmpty() }.joinToString("  ·  ").uppercase(),
                    style = AmbientType.provider, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(6.dp))
            BasicText(shown.title, style = AmbientType.heroTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (shown.episodeTitle.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                BasicText(shown.episodeTitle, style = AmbientType.rowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (shown.description.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                BasicText(shown.description, style = AmbientType.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            shown.remainingMs?.let {
                Spacer(Modifier.height(10.dp))
                BasicText(TimeText.remaining(it), style = AmbientType.rowValue, maxLines = 1)
            }
            shown.progress?.let {
                Spacer(Modifier.height(7.dp))
                Box(Modifier.fillMaxWidth(0.6f)) { ProgressBar(it) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PosterRow(
    items: List<WatchNextItem>,
    appsByPackage: Map<String, AppEntry>,
    focus: FocusRequester,
    onFocused: (WatchNextItem) -> Unit,
    onOpen: (WatchNextItem) -> Unit,
    modifier: Modifier,
) {
    val state = rememberLazyListState()
    val gap = AlternativeLayout.posterGap
    val scope = rememberCoroutineScope()
    Column(modifier) {
        BasicText("Continue Watching", style = AmbientType.sectionLabel, modifier = Modifier.padding(start = gap))
        Spacer(Modifier.height(18.dp))
        CompositionLocalProvider(LocalBringIntoViewSpec provides ManualScroll) {
            LazyRow(
                state = state,
                modifier = Modifier.fillMaxWidth().focusRequester(focus).focusRestorer(),
                contentPadding = PaddingValues(start = gap, end = AlternativeLayout.posterEndPadding),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                    Poster(
                        item = item,
                        app = appsByPackage[item.packageName],
                        onFocused = {
                            onFocused(item)
                            scope.launch { state.animateScrollToItem(index) }
                        },
                        onClick = { onOpen(item) },
                        modifier = Modifier.graphicsLayer { alpha = state.leadingFade(index) },
                    )
                }
            }
        }
    }
}

private fun LazyListState.leadingFade(index: Int): Float {
    val info = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return 1f
    return (1f + info.offset.toFloat() / info.size).coerceIn(0f, 1f)
}

@Composable
private fun Poster(item: WatchNextItem, app: AppEntry?, onFocused: () -> Unit, onClick: () -> Unit, modifier: Modifier) {
    val repo = LocalGraph.current.watchNext
    val height = AlternativeLayout.posterHeight
    val heightPx = with(LocalDensity.current) { height.roundToPx() }
    val image: ImageBitmap? by produceState<ImageBitmap?>(null, item.posterUri, heightPx) {
        value = repo.poster(item, (heightPx * AlternativeLayout.POSTER_ASPECT).toInt(), heightPx)
    }
    Box(modifier) {
        FocusTile(
            size = height,
            aspect = AlternativeLayout.POSTER_ASPECT,
            cornerFraction = AlternativeLayout.POSTER_CORNER_FRACTION,
            focusScale = AlternativeLayout.POSTER_FOCUS_SCALE,
            modifier = Modifier.semantics { contentDescription = item.title },
            onFocusChange = { if (it) onFocused() },
            onClick = onClick,
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                WatchArtwork(
                    image, app,
                    RoundedCornerShape(percent = (AlternativeLayout.POSTER_CORNER_FRACTION * 100).toInt()),
                    iconSize = 48.dp,
                    modifier = Modifier.fillMaxSize(),
                )
                item.progress?.let { ProgressBar(it, Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) }
            }
        }
    }
}
