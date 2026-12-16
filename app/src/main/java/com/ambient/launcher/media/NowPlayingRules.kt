package com.ambient.launcher.media

object NowPlayingRules {
    /** A paused track is forgotten after this long, so an old song gives way to the weather. */
    const val PAUSED_TIMEOUT_MS = 10 * 60_000L

    /** [pausedForMs] is null when the app doesn't say when it paused. */
    fun shows(title: String, playing: Boolean, paused: Boolean, pausedForMs: Long?): Boolean =
        title.isNotBlank() && (playing || (paused && (pausedForMs ?: 0L) < PAUSED_TIMEOUT_MS))
}
