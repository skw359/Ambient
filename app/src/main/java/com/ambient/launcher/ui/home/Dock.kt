package com.ambient.launcher.ui.home

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import com.ambient.launcher.apps.AppEntry
import com.ambient.launcher.data.DockOps
import com.ambient.launcher.apps.WIDE_TILE_ASPECT
import com.ambient.launcher.apps.WIDE_TILE_CORNER_FRACTION
import com.ambient.launcher.ui.components.Backdrop
import com.ambient.launcher.ui.components.GearIcon
import com.ambient.launcher.ui.components.ChevronDownIcon
import com.ambient.launcher.ui.components.glass
import com.ambient.launcher.ui.theme.AmbientColors
import com.ambient.launcher.ui.theme.AmbientType

/**
 * Dock geometry on the 960 x 540 dp canvas. Tiles are 16:9 app banners, as on TV home screens, in
 * a single row of at most six apps (DockOps.MAX_DOCK_SIZE) at full size. The shrink-to-fit and
 * scrolling below only matter if that limit is raised. Gaps and padding scale with the tile so the proportions stay the same.
 */
object DockLayout {
    val maxTile = 56.dp
    val minTile = 36.dp
    /** Gap between tiles and panel padding, as a fraction of the tile height. */
    const val SPACING = 0.30f
    val maxWidth = 920.dp
    val captionHeight = 22.dp
    const val FOCUS_SCALE = 1.12f
    const val CORNER_FRACTION = WIDE_TILE_CORNER_FRACTION

    /** Tile height that fits [appCount] banners plus the Settings tile in [maxWidth]. */
    fun tileHeight(appCount: Int): Dp {
        val units = appCount * (WIDE_TILE_ASPECT + SPACING) + 1 + 2 * SPACING
        return (maxWidth.value / units).coerceIn(minTile.value, maxTile.value).dp
    }

    /** Width of the glass panel for [appCount] apps (before the [maxWidth] cap). */
    fun panelWidth(appCount: Int): Dp {
        val h = tileHeight(appCount)
        return h * (appCount * (WIDE_TILE_ASPECT + SPACING) + 1 + 2 * SPACING)
    }

    /** Height of the glass panel for [appCount] apps. */
    fun panelHeight(appCount: Int) = tileHeight(appCount) * (1 + 2 * SPACING)

    // ---- Lifted (apps grid) layout: the dock row moves to the top and the other apps line up
    // below it in the same columns. -----------------------------------------------------------

    /** Top of the "All Apps" title above the grid. */
    val titleTop = 36.dp
    /** Top of the dock row's tiles once lifted (below the title). */
    val liftedRowTop = 92.dp
    /** Space between grid rows: a little more than between columns, with room for the focused tile's name. */
    val rowGap = 26.dp
    /** Grid columns: the dock's banner slots, so the grid lines up under the dock row. */
    const val COLUMNS = DockOps.MAX_DOCK_SIZE

    private fun panelLeft(appCount: Int) = (CANVAS_W - panelWidth(appCount).coerceAtMost(maxWidth)) / 2

    /** Left edge of the first column (dock row and grid alike, once lifted). */
    val gridLeft get() = panelLeft(COLUMNS) + tileHeight(COLUMNS) * SPACING

    /** Top of the first grid row's tiles. */
    val gridTop get() = liftedRowTop + tileHeight(COLUMNS) + rowGap

    /** How far the dock (resting at the bottom, [appCount] apps) moves when fully lifted. */
    fun liftX(appCount: Int) = panelLeft(COLUMNS) - panelLeft(appCount)
    fun liftY(appCount: Int): Dp {
        val restingTileTop = CANVAS_H - bottomMargin - captionHeight - panelHeight(appCount) + tileHeight(appCount) * SPACING
        return liftedRowTop - restingTileTop
    }

    val bottomMargin = 1.dp
    private val CANVAS_W = 960.dp
    private val CANVAS_H = 540.dp
}

/**
 * Lets the home screen put focus back on the dock: on the tile focused last, or a given one.
 * Plain fields (not state): focus moves never recompose anything through this.
 */
@Stable
class DockFocus {
    internal var requesters: List<FocusRequester> = emptyList()
    /** Index of the dock tile focused last (the Settings tile is the last index). */
    var lastIndex = 0
        internal set

    fun restore(index: Int = lastIndex) {
        val r = requesters.getOrNull(index.coerceIn(0, (requesters.size - 1).coerceAtLeast(0))) ?: return
        runCatching { r.requestFocus() }
    }
}

/**
 * Floating dock: the pinned apps, then Settings. The rest of the apps sit "below" it: Down lifts
 * the dock to the top of the screen ([lift] 0 → 1, animated by the caller) where it becomes the
 * first row of the apps grid; a hint under the dock says so. While lifted ([expanded]) Down moves
 * into the grid and Up lowers the dock again. Holding select (or Menu) on an app opens
 * its menu; "Move" puts the dock in reorder mode where left/right move the app and select or Back
 * confirms.
 */
@Composable
fun Dock(
    apps: List<AppEntry>,
    backdrop: Backdrop,
    firstFocus: FocusRequester,
    movingKey: String?,
    onMove: (String, Int) -> Unit,
    onMoveDone: () -> Unit,
    onLaunch: (AppEntry, LayoutCoordinates?) -> Unit,
    onMenu: (AppEntry) -> Unit,
    onSettings: () -> Unit,
    onAllApps: () -> Unit,
    onCollapse: () -> Unit,
    expanded: Boolean,
    lift: () -> Float,
    focus: DockFocus,
    showLabels: Boolean,
    modifier: Modifier = Modifier,
) {
    // Held in state objects read only by DockCaption, so focus moves don't recompose the dock.
    val focusedLabel = remember { mutableStateOf<String?>(null) }
    val dockFocused = remember { mutableStateOf(false) }
    val tileH = DockLayout.tileHeight(apps.size)
    val tileW = tileH * WIDE_TILE_ASPECT
    val gap = tileH * DockLayout.SPACING
    val scroll = rememberScrollState()
    val requesters = remember(apps.size) { List(apps.size + 1) { FocusRequester() } }
    SideEffect { focus.requesters = requesters }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.widthIn(max = DockLayout.maxWidth), contentAlignment = Alignment.Center) {
            // The glass panel fades away as the dock lifts, leaving the tiles as the grid's top row.
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = 1f - lift() }
                    .glass(
                        backdrop,
                        RoundedCornerShape(tileH * (DockLayout.SPACING + DockLayout.CORNER_FRACTION)),
                        tint = AmbientColors.dockTint,
                        border = AmbientColors.dockBorder,
                        flatTint = AmbientColors.dockFlatTint,
                    ),
            )
            Layout(
                modifier = Modifier
                    .horizontalScroll(scroll)
                    .padding(gap)
                    .onPreviewKeyEvent { e ->
                        val moving = movingKey
                        if (moving == null) {
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            val code = e.nativeKeyEvent.keyCode
                            return@onPreviewKeyEvent when {
                                // Resting: Down lifts the dock and brings up the other apps.
                                !expanded && code == NativeKeyEvent.KEYCODE_DPAD_DOWN -> {
                                    if (e.nativeKeyEvent.repeatCount == 0) onAllApps()
                                    true
                                }
                                // Lifted: Up (nothing above the top row) lowers it again.
                                expanded && code == NativeKeyEvent.KEYCODE_DPAD_UP -> {
                                    if (e.nativeKeyEvent.repeatCount == 0) onCollapse()
                                    true
                                }
                                else -> false
                            }
                        }
                        if (e.type != KeyEventType.KeyDown) {
                            // Swallow the key-up of the confirm press as well.
                            return@onPreviewKeyEvent e.nativeKeyEvent.keyCode in confirmKeys
                        }
                        when (e.nativeKeyEvent.keyCode) {
                            NativeKeyEvent.KEYCODE_DPAD_LEFT -> { onMove(moving, -1); true }
                            NativeKeyEvent.KEYCODE_DPAD_RIGHT -> { onMove(moving, 1); true }
                            NativeKeyEvent.KEYCODE_DPAD_UP, NativeKeyEvent.KEYCODE_DPAD_DOWN -> true
                            in confirmKeys -> { onMoveDone(); true }
                            else -> false
                        }
                    }
                    .onFocusChanged { dockFocused.value = it.hasFocus }
                    .focusRestorer()
                    .focusGroup(),
                content = {
                    apps.forEachIndexed { index, app ->
                        key(app.key) {
                            val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
                            FocusTile(
                                size = tileH,
                                aspect = WIDE_TILE_ASPECT,
                                cornerFraction = DockLayout.CORNER_FRACTION,
                                focusStyle = FocusStyle.SHADOW,
                                focusScale = DockLayout.FOCUS_SCALE,
                                modifier = (if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                                    .focusRequester(requesters[index]),
                                lifted = movingKey == app.key,
                                // Under the tile only while lifted; resting, the caption below the dock shows it.
                                label = if (showLabels) app.label else null,
                                labelAlpha = lift,
                                onFocusChange = { if (it) { focusedLabel.value = app.label; focus.lastIndex = index } },
                                onPositioned = { coords[0] = it },
                                onLongClick = { if (movingKey == null) onMenu(app) },
                                onClick = { if (movingKey == null) onLaunch(app, coords[0]) },
                            ) { AppArtwork(app, wide = true) }
                        }
                    }
                    FocusTile(
                        size = tileH,
                        cornerFraction = DockLayout.CORNER_FRACTION,
                        focusStyle = FocusStyle.SHADOW,
                        focusScale = DockLayout.FOCUS_SCALE,
                        modifier = (if (apps.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier)
                            .focusRequester(requesters[apps.size]),
                        label = if (showLabels) "Settings" else null,
                        labelAlpha = lift,
                        onFocusChange = { if (it) { focusedLabel.value = "Settings"; focus.lastIndex = apps.size } },
                        onClick = onSettings,
                    ) { UtilityTile(tileH, DockLayout.CORNER_FRACTION) { GearIcon(Modifier.size(tileH * 0.44f)) } }
                },
            ) { measurables, _ ->
                // One row: the apps, then the square Settings tile.
                val w = tileW.roundToPx()
                val h = tileH.roundToPx()
                val g = gap.roundToPx()
                val n = apps.size
                val placeables = measurables.map { it.measure(Constraints()) }
                layout(n * (w + g) + h, h) {
                    placeables.forEachIndexed { i, p -> p.place(i * (w + g), 0) }
                }
            }
        }
        Box(
            Modifier
                .width(DockLayout.panelWidth(apps.size).coerceAtMost(DockLayout.maxWidth))
                .graphicsLayer { alpha = 1f - lift() },
        ) {
            DockCaption(
                label = focusedLabel,
                dockFocused = dockFocused,
                moving = movingKey != null,
                show = showLabels,
                modifier = Modifier.align(Alignment.TopCenter),
            )
            if (movingKey == null) AllAppsHint(dockFocused, Modifier.align(Alignment.TopEnd).padding(end = 6.dp))
        }
    }
}

/** Caption for the focused tile, in the margin below the dock. */
@Composable
private fun DockCaption(label: State<String?>, dockFocused: State<Boolean>, moving: Boolean, show: Boolean, modifier: Modifier) {
    Box(modifier.height(DockLayout.captionHeight).padding(top = 5.dp), contentAlignment = Alignment.TopCenter) {
        val text = when {
            moving -> "Move with ◀ ▶  ·  press select when done"
            show && dockFocused.value -> label.value.orEmpty()
            else -> ""
        }
        BasicText(text, style = AmbientType.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** "All apps ⌄" under the dock's right end: brighter while the dock has focus. */
@Composable
private fun AllAppsHint(dockFocused: State<Boolean>, modifier: Modifier) {
    Row(
        modifier
            .height(DockLayout.captionHeight)
            .padding(top = 5.dp)
            .graphicsLayer { alpha = if (dockFocused.value) 0.9f else 0.55f },
        verticalAlignment = Alignment.Top,
    ) {
        BasicText("All apps", style = AmbientType.caption)
        Spacer(Modifier.width(3.dp))
        ChevronDownIcon(Modifier.padding(top = 1.dp).size(12.dp), color = AmbientColors.textSecondary)
    }
}

private val confirmKeys = setOf(
    NativeKeyEvent.KEYCODE_DPAD_CENTER,
    NativeKeyEvent.KEYCODE_ENTER,
    NativeKeyEvent.KEYCODE_NUMPAD_ENTER,
    NativeKeyEvent.KEYCODE_BACK,
)
