package com.ambient.launcher.core

import android.graphics.Bitmap

/**
 * Moves a finished bitmap into graphics memory (call off the main thread). It is uploaded here, once,
 * so the first frame that draws it has nothing to upload and no second copy stays in the app's heap.
 * Falls back to the original bitmap where hardware bitmaps aren't available; otherwise recycles it.
 */
fun Bitmap.toHardware(): Bitmap {
    val hw = runCatching { copy(Bitmap.Config.HARDWARE, false) }.getOrNull() ?: return also { it.prepareToDraw() }
    recycle()
    return hw
}
