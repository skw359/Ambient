package com.ambient.launcher

import com.ambient.launcher.media.NowPlayingRules
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NowPlayingRulesTest {
    private val limit = NowPlayingRules.PAUSED_TIMEOUT_MS

    @Test
    fun showsWhilePlaying() {
        assertTrue(NowPlayingRules.shows("Song", playing = true, paused = false, pausedForMs = limit * 2))
    }

    @Test
    fun pausedTrackExpires() {
        assertTrue(NowPlayingRules.shows("Song", playing = false, paused = true, pausedForMs = limit - 1))
        assertFalse(NowPlayingRules.shows("Song", playing = false, paused = true, pausedForMs = limit))
        assertTrue(NowPlayingRules.shows("Song", playing = false, paused = true, pausedForMs = null))
    }

    @Test
    fun hidesWhenStoppedOrUntitled() {
        assertFalse(NowPlayingRules.shows("Song", playing = false, paused = false, pausedForMs = null))
        assertFalse(NowPlayingRules.shows("  ", playing = true, paused = false, pausedForMs = null))
    }
}
