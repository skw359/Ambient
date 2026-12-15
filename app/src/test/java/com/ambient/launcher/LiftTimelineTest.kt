package com.ambient.launcher

import com.ambient.launcher.ui.home.LiftTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiftTimelineTest {
    private val tl = LiftTimeline(rows = 3)

    @Test fun everythingRestsAtZeroAndArrivesAtOne() {
        listOf(tl.dock(0f), tl.title(0f), tl.row(0f, 0), tl.row(0f, 2)).forEach { assertEquals(0f, it, 1e-4f) }
        listOf(tl.dock(1f), tl.title(1f), tl.row(1f, 0), tl.row(1f, 2)).forEach { assertEquals(1f, it, 1e-4f) }
    }

    @Test fun dockLeadsAndRowsFollowInOrder() {
        val t = 0.4f
        assertTrue(tl.dock(t) > tl.row(t, 0))
        assertTrue(tl.row(t, 0) > tl.row(t, 1))
        assertTrue(tl.row(t, 1) > tl.row(t, 2))
    }

    @Test fun durationGrowsWithRowsButIsCapped() {
        assertTrue(LiftTimeline(1).totalMs < LiftTimeline(3).totalMs)
        assertEquals(LiftTimeline(4).totalMs, LiftTimeline(12).totalMs)
    }
}
