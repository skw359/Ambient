package com.ambient.launcher.ui.home

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.dp
import com.ambient.launcher.apps.AppEntry
import com.ambient.launcher.apps.WIDE_TILE_ASPECT
import com.ambient.launcher.ui.theme.AmbientMotion
import kotlinx.coroutines.android.awaitFrame

/**
 * The apps grid's entrance, as one timeline (t = 0..1 over [totalMs]): the dock row rises first,
 * the title follows, then each grid row slides up a beat after the one above it. Each part has
 * its own decelerating ease, so staggered parts start and finish smoothly rather than all at once.
 * (Closing doesn't use it: the home screen lowers everything in one quick motion.)
 */
class LiftTimeline(rows: Int) {
    /** Rows that get their own beat; further rows (scrolled off screen) move with the last one. */
    private val staggered = rows.coerceIn(1, MAX_STAGGERED_ROWS)
    val totalMs: Int = maxOf(DOCK_MS, ROW_START_MS + (staggered - 1) * ROW_STAGGER_MS + ROW_MS)

    fun dock(t: Float) = part(t, 0, DOCK_MS)
    fun title(t: Float) = part(t, TITLE_START_MS, ROW_MS)
    fun row(t: Float, index: Int) = part(t, ROW_START_MS + index.coerceAtMost(staggered - 1) * ROW_STAGGER_MS, ROW_MS)

    private fun part(t: Float, startMs: Int, durationMs: Int): Float {
        val x = ((t * totalMs - startMs) / durationMs).coerceIn(0f, 1f)
        return AmbientMotion.focusEasing.transform(x)
    }

    companion object {
        const val DOCK_MS = 380
        const val TITLE_START_MS = 90
        const val ROW_START_MS = 140
        const val ROW_STAGGER_MS = 75
        const val ROW_MS = 340
        const val MAX_STAGGERED_ROWS = 4
    }
}

/**
 * The apps that are not in the dock, laid out under the lifted dock row in the same columns and
 * tile size, so the two read as one grid. [rowMotion] sets each row's alpha and offset (given
 * its index) as the grid comes and goes; once shown, focus goes to the tile below the dock tile the
 * user came from ([startColumn]). Scrolls if there are more apps than fit.
 */
@Composable
fun AppsGrid(
    apps: List<AppEntry>,
    startColumn: Int,
    showLabels: Boolean,
    rowMotion: GraphicsLayerScope.(row: Int) -> Unit,
    onLaunch: (AppEntry, LayoutCoordinates?) -> Unit,
    onMenu: (AppEntry) -> Unit,
    modifier: Modifier = Modifier,
    onUp: (() -> Unit)? = null,
) {
    val cols = DockLayout.COLUMNS
    val tileH = DockLayout.tileHeight(cols)
    val gap = tileH * DockLayout.SPACING
    val firstRow = remember { List(cols) { FocusRequester() } }
    LaunchedEffect(Unit) {
        if (apps.isEmpty()) return@LaunchedEffect
        awaitFrame()
        val col = startColumn.coerceIn(0, minOf(cols, apps.size) - 1)
        runCatching { firstRow[col].requestFocus() }
    }
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            // Room for the focused tile's scale-up above the first row and its name below the last.
            .padding(top = SCALE_ROOM, bottom = 32.dp)
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(DockLayout.rowGap),
    ) {
        apps.chunked(cols).forEachIndexed { r, row ->
            Row(
                Modifier
                    .graphicsLayer { rowMotion(r) }
                    .then(if (r == 0 && onUp != null) Modifier.verticalKeys(onUp = onUp) else Modifier),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                row.forEachIndexed { c, app ->
                    key(app.key) {
                        val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
                        FocusTile(
                            size = tileH,
                            aspect = WIDE_TILE_ASPECT,
                            cornerFraction = DockLayout.CORNER_FRACTION,
                            focusStyle = FocusStyle.SHADOW,
                            focusScale = DockLayout.FOCUS_SCALE,
                            modifier = if (r == 0) Modifier.focusRequester(firstRow[c]) else Modifier,
                            label = if (showLabels) app.label else null,
                            onPositioned = { coords[0] = it },
                            onLongClick = { onMenu(app) },
                            onClick = { onLaunch(app, coords[0]) },
                        ) { AppArtwork(app, wide = true) }
                    }
                }
            }
        }
    }
}

/** Space kept above the grid's first row (inside its scroll area) for the focus scale-up. */
val SCALE_ROOM = 12.dp
