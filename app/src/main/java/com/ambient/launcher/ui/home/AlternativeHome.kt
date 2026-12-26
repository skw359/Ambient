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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ambient.launcher.apps.AppEntry
import com.ambient.launcher.apps.TILE_CORNER_FRACTION
import com.ambient.launcher.apps.WIDE_TILE_ASPECT
import com.ambient.launcher.media.WatchNextItem
import com.ambient.launcher.ui.LocalGraph
import com.ambient.launcher.ui.components.AppsIcon
import com.ambient.launcher.ui.components.Backdrop
import com.ambient.launcher.ui.components.glass
import com.ambient.launcher.ui.theme.AmbientColors
import com.ambient.launcher.ui.theme.AmbientMotion
import com.ambient.launcher.ui.theme.AmbientType
import com.ambient.launcher.ui.theme.CANVAS_WIDTH_DP
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.roundToInt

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
    val dockTile = 44.dp
    val dockRise = 14.dp
    const val DOCK_FOCUS_SCALE = 1.22f
    val dockGap = dockTile * DockLayout.SPACING
    private const val DOCK_MAX_WIDTH_FRACTION = 0.9f

    val dockVisibleTiles: Int
        get() {
            val room = CANVAS_WIDTH_DP.dp * DOCK_MAX_WIDTH_FRACTION - dockTile - dockGap * 2
            return floor(room / (dockTile * WIDE_TILE_ASPECT + dockGap)).toInt()
        }

    fun firstVisibleTile(current: Int, index: Int): Int = current.coerceIn(index - dockVisibleTiles + 1, index.coerceAtLeast(0))
}

class QuickAction(val label: String, val icon: @Composable (Modifier) -> Unit, val onClick: () -> Unit)

@Composable
fun AlternativeHome(
    dockApps: List<AppEntry>,
    watchItems: List<WatchNextItem>,
    appsByPackage: Map<String, AppEntry>,
    quickActions: List<QuickAction>,
    backdrop: Backdrop,
    firstFocus: FocusRequester,
    dockFocus: DockFocus,
    movingKey: String?,
    showLabels: Boolean,
    focusable: () -> Boolean,
    visibility: () -> Float,
    dockSink: () -> Float,
    onMove: (String, Int) -> Unit,
    onMoveDone: () -> Unit,
    onLaunch: (AppEntry, LayoutCoordinates?) -> Unit,
    onMenu: (AppEntry) -> Unit,
    onAllApps: () -> Unit,
    onOpen: (WatchNextItem) -> Unit,
    status: @Composable () -> Unit,
    nowPlaying: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val quickFocus = remember { FocusRequester() }
    val watchFocus = remember { FocusRequester() }
    val watching = watchItems.isNotEmpty()
    var selectedId by remember { mutableStateOf<Long?>(null) }
    val selected = watchItems.firstOrNull { it.id == selectedId } ?: watchItems.firstOrNull()
    val fade = Modifier.graphicsLayer { alpha = visibility() }

    Box(
        modifier
            .focusProperties { onEnter = { if (!focusable()) cancelFocusChange() } }
            .focusGroup(),
    ) {
        if (watching) Spacer(Modifier.fillMaxSize().then(fade).detailsScrim(backdrop))
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            TopRow(
                status = status,
                nowPlaying = nowPlaying,
                actions = quickActions,
                backdrop = backdrop,
                modifier = fade.verticalKeys(
                    onDown = { if (watching) watchFocus.requestFocus() else dockFocus.restore() },
                ).keepHorizontalFocus(),
                focus = quickFocus,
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
                        focus = watchFocus,
                        onFocused = { selectedId = it.id },
                        onOpen = onOpen,
                        modifier = Modifier
                            .weight(1f)
                            .verticalKeys(onUp = { quickFocus.requestFocus() }, onDown = { dockFocus.restore() })
                            .keepHorizontalFocus(),
                    )
                }
            }
            FloatingDock(
                apps = dockApps,
                backdrop = backdrop,
                firstFocus = firstFocus,
                focus = dockFocus,
                movingKey = movingKey,
                showLabels = showLabels,
                onMove = onMove,
                onMoveDone = onMoveDone,
                onLaunch = onLaunch,
                onMenu = onMenu,
                onAllApps = onAllApps,
                onUp = { if (watching) watchFocus.requestFocus() else quickFocus.requestFocus() },
                modifier = Modifier
                    .padding(bottom = DockLayout.bottomMargin)
                    .graphicsLayer {
                        alpha = visibility()
                        translationY = dockSink() * ScreensaverLayout.DOCK_SINK.dp.toPx()
                    },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private object ManualScroll : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
}

private fun Modifier.keepHorizontalFocus(): Modifier = this
    .focusProperties {
        onExit = {
            if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange()
        }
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FloatingDock(
    apps: List<AppEntry>,
    backdrop: Backdrop,
    firstFocus: FocusRequester,
    focus: DockFocus,
    movingKey: String?,
    showLabels: Boolean,
    onMove: (String, Int) -> Unit,
    onMoveDone: () -> Unit,
    onLaunch: (AppEntry, LayoutCoordinates?) -> Unit,
    onMenu: (AppEntry) -> Unit,
    onAllApps: () -> Unit,
    onUp: () -> Unit,
    modifier: Modifier,
) {
    val focusedLabel = remember { mutableStateOf<String?>(null) }
    val dockFocused = remember { mutableStateOf(false) }
    val tile = AlternativeLayout.dockTile
    val gap = AlternativeLayout.dockGap
    val density = LocalDensity.current
    val gapPx = with(density) { gap.roundToPx() }
    val pitchPx = with(density) { (tile * WIDE_TILE_ASPECT).roundToPx() } + gapPx
    val viewport = with(density) { (gapPx + pitchPx * AlternativeLayout.dockVisibleTiles).toDp() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val reveal: (Int) -> Unit = { index ->
        val first = AlternativeLayout.firstVisibleTile((scroll.value.toFloat() / pitchPx).roundToInt(), index)
        scope.launch { scroll.animateScrollTo(first * pitchPx, tween(AmbientMotion.FADE_MS, easing = AmbientMotion.focusEasing)) }
    }
    LaunchedEffect(movingKey, apps) {
        val index = apps.indexOfFirst { it.key == movingKey }
        if (index >= 0) reveal(index)
    }
    val requesters = remember(apps.size) { List(apps.size + 1) { FocusRequester() } }
    SideEffect { focus.requesters = requesters }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Spacer(
                Modifier.matchParentSize().glass(
                    backdrop,
                    RoundedCornerShape(tile * (DockLayout.SPACING + DockLayout.CORNER_FRACTION)),
                    tint = AmbientColors.dockTint,
                    border = AmbientColors.dockBorder,
                    flatTint = AmbientColors.dockFlatTint,
                ),
            )
            Row(
                Modifier
                    .onPreviewKeyEvent { e -> movingKey != null && reorderKey(e, movingKey, onMove, onMoveDone) }
                    .verticalKeys(onUp = onUp)
                    .onPreviewKeyEvent { e ->
                        val step = when (e.nativeKeyEvent.keyCode) {
                            NativeKeyEvent.KEYCODE_DPAD_LEFT -> -1
                            NativeKeyEvent.KEYCODE_DPAD_RIGHT -> 1
                            else -> return@onPreviewKeyEvent false
                        }
                        if (e.type == KeyEventType.KeyDown) focus.restore(focus.lastIndex + step)
                        true
                    }
                    .onFocusChanged { dockFocused.value = it.hasFocus }
                    .focusRestorer()
                    .focusGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompositionLocalProvider(LocalBringIntoViewSpec provides ManualScroll) {
                    Row(
                        Modifier.widthIn(max = viewport).horizontalScroll(scroll).padding(gap),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        apps.forEachIndexed { index, app ->
                            key(app.key) {
                                val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
                                FocusTile(
                                    size = tile,
                                    aspect = WIDE_TILE_ASPECT,
                                    cornerFraction = DockLayout.CORNER_FRACTION,
                                    focusStyle = FocusStyle.SHADOW,
                                    focusScale = AlternativeLayout.DOCK_FOCUS_SCALE,
                                    focusRise = AlternativeLayout.dockRise,
                                    modifier = (if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                                        .focusRequester(requesters[index]),
                                    lifted = movingKey == app.key,
                                    onFocusChange = { if (it) { focusedLabel.value = app.label; focus.lastIndex = index; reveal(index) } },
                                    onPositioned = { coords[0] = it },
                                    onLongClick = { if (movingKey == null) onMenu(app) },
                                    onClick = { if (movingKey == null) onLaunch(app, coords[0]) },
                                ) { AppArtwork(app, wide = true) }
                            }
                        }
                    }
                }
                Box(Modifier.padding(start = if (apps.isEmpty()) gap else 0.dp, end = gap)) {
                    FocusTile(
                        size = tile,
                        cornerFraction = DockLayout.CORNER_FRACTION,
                        focusStyle = FocusStyle.SHADOW,
                        focusScale = AlternativeLayout.DOCK_FOCUS_SCALE,
                        focusRise = AlternativeLayout.dockRise,
                        modifier = (if (apps.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier)
                            .focusRequester(requesters[apps.size]),
                        onFocusChange = { if (it) { focusedLabel.value = "All apps"; focus.lastIndex = apps.size } },
                        onClick = onAllApps,
                    ) {
                        UtilityTile(tile, DockLayout.CORNER_FRACTION) {
                            AppsIcon(Modifier.size(tile * 0.5f).semantics { contentDescription = "All apps" })
                        }
                    }
                }
            }
        }
        DockCaption(focusedLabel, dockFocused, moving = movingKey != null, show = showLabels, modifier = Modifier)
    }
}
