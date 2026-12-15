package com.ambient.launcher

import androidx.compose.ui.unit.dp
import com.ambient.launcher.ui.home.DockLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DockLayoutTest {
    @Test fun fewAppsUseFullSizeTiles() {
        assertEquals(DockLayout.maxTile, DockLayout.tileHeight(5))
    }

    @Test fun tilesShrinkSoAppsFitOneRow() {
        val h = DockLayout.tileHeight(10)
        assertTrue(h < DockLayout.maxTile && h > DockLayout.minTile)
        // 10 banners + the Settings tile, gaps and padding fit within the dock's width.
        assertTrue(DockLayout.panelWidth(10).value <= DockLayout.maxWidth.value + 0.01f)
    }

    @Test fun manyAppsStopAtMinimumSize() {
        assertEquals(DockLayout.minTile, DockLayout.tileHeight(30))
        assertEquals(36.dp, DockLayout.minTile)
    }
}
