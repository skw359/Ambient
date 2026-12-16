package com.ambient.launcher.media

object NowPlayingRules {
    /** A paused track is forgotten after this long, so yesterday's song doesn't linger. */
    const val PAUSED_TIMEOUT_MS = 30 * 60_000L

    /** [pausedForMs] is null when the app doesn't say when it paused. */
    fun shows(title: String, playing: Boolean, paused: Boolean, pausedForMs: Long?): Boolean =
        title.isNotBlank() && (playing || (paused && (pausedForMs ?: 0L) < PAUSED_TIMEOUT_MS))
}
