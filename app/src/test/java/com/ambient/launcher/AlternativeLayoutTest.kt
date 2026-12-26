package com.ambient.launcher

import com.ambient.launcher.ui.home.AlternativeLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlternativeLayoutTest {
    private val visible = AlternativeLayout.dockVisibleTiles

    @Test
    fun dockScrollsOnlyWhenTheTileIsOutOfView() {
        assertEquals(0, AlternativeLayout.firstVisibleTile(0, 0))
        assertEquals(0, AlternativeLayout.firstVisibleTile(0, visible - 1))
        assertEquals(1, AlternativeLayout.firstVisibleTile(0, visible))
        assertEquals(3, AlternativeLayout.firstVisibleTile(3, 3))
        assertEquals(2, AlternativeLayout.firstVisibleTile(3, 2))
    }

    @Test
    fun theOriginalDockFitsWithoutScrolling() {
        assertTrue(visible >= 6)
    }
}
