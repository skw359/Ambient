package com.ambient.launcher.ui.home

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.cos
import kotlin.math.sin

/**
 * Screensaver motion shared by the clock, the date line and the dock. Values are read only in
 * layer/draw phases, so the move into and out of the screensaver never recomposes the home screen.
 */
@Stable
class HomeMotion {
    /** 0 = normal home screen, 1 = screensaver (dock hidden, clock centred). */
    var progress by mutableFloatStateOf(0f)

    /** 0..1 fade of the scenery to black during the screensaver ("Fade to black" option). */
    var dim by mutableFloatStateOf(0f)

    /** Opacity for the clock and date line: softened as the scenery fades to black. */
    val textAlpha: Float get() = 1f - (1f - ScreensaverLayout.DIM_TEXT_ALPHA) * dim

    /** Slow burn-in protection drift while the screensaver is showing, in dp. */
    var driftX by mutableFloatStateOf(0f)
    var driftY by mutableFloatStateOf(0f)
}

object ScreensaverLayout {
    /**
     * Vertical distance (dp on the 960 x 540 canvas) that moves the date line + clock group
     * (51 dp .. 246 dp) so it is centred on the screen (270 dp).
     */
    const val CENTER_SHIFT = 122f

    /** Top of the Now playing line, below the centred clock (which ends at 368 dp). */
    const val PLAYING_TOP = 400f

    /** How far the dock sinks while fading out, in dp. */
    const val DOCK_SINK = 28f

    /** Clock/date opacity once fully dimmed (white at 40% on black). */
    const val DIM_TEXT_ALPHA = 0.4f

    /** How long the scenery takes to fade to black after the screensaver starts. */
    const val DIM_FADE_MS = 4000

    /** Keep the screen awake for Ambient's screensaver at most this long, then defer to the system. */
    const val MAX_AWAKE_MS = 4 * 60 * 60_000L

    /** A gentle, non-repeating-looking drift target for a given minute (±14 x ±10 dp). */
    fun drift(minute: Long): Pair<Float, Float> {
        val m = minute.toDouble()
        return (sin(m * 0.73) * 14).toFloat() to (cos(m * 0.51) * 10).toFloat()
    }
}
