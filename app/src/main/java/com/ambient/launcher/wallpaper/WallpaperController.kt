package com.ambient.launcher.wallpaper

import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import com.ambient.launcher.data.LauncherStore
import com.ambient.launcher.weather.WeatherSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/**
 * Keeps the selected wallpaper decoded and ready. Selection changes (manual, rotation,
 * time of day) are persisted first; loading follows the persisted state, so a
 * newer request always cancels an older decode.
 */
class WallpaperController(
    private val scope: CoroutineScope,
    private val store: LauncherStore,
    val catalog: WallpaperCatalog,
    private val loader: WallpaperLoader,
    private val weather: StateFlow<WeatherSnapshot?>,
) {
    /** Window size in pixels, set by the activity before the first frame. */
    val screenSize = MutableStateFlow<IntSize?>(null)

    private val _current = MutableStateFlow<LoadedWallpaper?>(null)
    val current: StateFlow<LoadedWallpaper?> = _current

    private data class Desired(val entry: WallpaperEntry, val depth: Boolean, val size: IntSize)

    init {
        scope.launch {
            combine(store.state.filterNotNull(), catalog.entries, screenSize.filterNotNull()) { state, entries, size ->
                if (entries.isEmpty()) return@combine null
                val prefs = state.prefs.wallpaper
                val entry = entries.firstOrNull { it.id == prefs.currentId }
                if (entry == null) {
                    // First run, or the selected wallpaper was deleted: choose and persist one.
                    choose(onlyIfMissing = true)
                    return@combine null
                }
                Desired(entry, prefs.depthEffect, size)
            }.filterNotNull().distinctUntilChanged().collectLatest(::load)
        }
    }

    private suspend fun load(d: Desired) {
        loader.load(d.entry, d.size.width, d.size.height, d.depth)?.let { _current.value = it }
    }

    fun currentPeriod(now: Long = System.currentTimeMillis()): DayPeriod {
        val zone = ZoneId.systemDefault()
        fun minuteOf(ms: Long?) = ms?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime() }?.let { it.hour * 60 + it.minute }
        val minute = minuteOf(now)!!
        val w = weather.value
        return WallpaperPicker.periodAt(minute, minuteOf(w?.sunrise), minuteOf(w?.sunset))
    }

    /** Called every minute while the home screen is visible. */
    fun tick(now: Long = System.currentTimeMillis()) = choose(onlyIfMissing = false, now = now)

    private fun choose(onlyIfMissing: Boolean, now: Long = System.currentTimeMillis()) {
        val entries = catalog.entries.value
        if (entries.isEmpty()) return
        val period = currentPeriod(now)
        store.launchUpdate { state ->
            val prefs = state.prefs.wallpaper
            val pool = WallpaperPicker.inCollection(entries, prefs.collection)
            val current = entries.firstOrNull { it.id == prefs.currentId }
            if (onlyIfMissing) {
                if (current != null) return@launchUpdate state
            } else if (!WallpaperPicker.shouldChange(prefs, current, period, now, pool)) {
                return@launchUpdate state
            }
            // The first wallpaper always suits the time of day; later ones only when asked to.
            val usePeriod = if (prefs.matchTimeOfDay || current == null) period else null
            val next = WallpaperPicker.pick(pool, prefs.currentId, usePeriod) ?: return@launchUpdate state
            if (current != null && next.id == current.id) return@launchUpdate state
            state.updatePrefs { it.copy(wallpaper = it.wallpaper.copy(currentId = next.id, lastChangedAt = now)) }
        }
    }

    private val thumbnails = android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(32)

    /** Small 16:9 preview for the wallpaper picker. */
    suspend fun thumbnail(entry: WallpaperEntry, widthPx: Int): androidx.compose.ui.graphics.ImageBitmap? {
        val key = "${entry.id}@$widthPx"
        thumbnails.get(key)?.let { return it }
        return loader.thumbnail(entry, widthPx)?.let { bmp ->
            bmp.prepareToDraw()
            bmp.asImageBitmap().also { thumbnails.put(key, it) }
        }
    }

    fun select(id: String) = store.updatePrefs {
        it.copy(wallpaper = it.wallpaper.copy(currentId = id, lastChangedAt = System.currentTimeMillis()))
    }

    fun next() {
        val state = store.state.value ?: return
        val prefs = state.prefs.wallpaper
        val pool = WallpaperPicker.inCollection(catalog.entries.value, prefs.collection)
        val next = WallpaperPicker.pick(pool, prefs.currentId, if (prefs.matchTimeOfDay) currentPeriod() else null) ?: return
        select(next.id)
    }
}
