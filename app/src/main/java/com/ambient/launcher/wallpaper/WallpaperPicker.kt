package com.ambient.launcher.wallpaper

import com.ambient.launcher.data.WallpaperCollection
import com.ambient.launcher.data.WallpaperPrefs
import kotlin.random.Random

/** Pure wallpaper selection rules (rotation, collections, time of day). */
object WallpaperPicker {
    private const val DEFAULT_SUNRISE = 6 * 60 + 30
    private const val DEFAULT_SUNSET = 18 * 60 + 30

    /**
     * Period for a local [minuteOfDay]. Uses real sunrise/sunset minutes when known (from the
     * weather service), otherwise typical values.
     */
    fun periodAt(minuteOfDay: Int, sunriseMinute: Int? = null, sunsetMinute: Int? = null): DayPeriod {
        val rise = sunriseMinute ?: DEFAULT_SUNRISE
        val set = sunsetMinute ?: DEFAULT_SUNSET
        return when {
            minuteOfDay in (rise - 60) until (rise + 60) -> DayPeriod.DAWN
            minuteOfDay in (rise + 60) until (set - 60) -> DayPeriod.DAY
            minuteOfDay in (set - 60) until (set + 75) -> DayPeriod.DUSK
            else -> DayPeriod.NIGHT
        }
    }

    fun inCollection(all: List<WallpaperEntry>, collection: WallpaperCollection): List<WallpaperEntry> {
        val filtered = when (collection) {
            WallpaperCollection.ALL -> all
            WallpaperCollection.BUNDLED -> all.filter { it.bundled }
            WallpaperCollection.IMPORTED -> all.filter { !it.bundled }
        }
        return filtered.ifEmpty { all }
    }

    fun suits(entry: WallpaperEntry, period: DayPeriod?) =
        period == null || entry.periods.isEmpty() || period in entry.periods

    /** Picks a wallpaper other than [currentId], preferring ones that suit [period]. */
    fun pick(candidates: List<WallpaperEntry>, currentId: String?, period: DayPeriod?, random: Random = Random): WallpaperEntry? {
        if (candidates.isEmpty()) return null
        val suitable = candidates.filter { suits(it, period) }.ifEmpty { candidates }
        val others = suitable.filter { it.id != currentId }.ifEmpty { suitable }
        return others[random.nextInt(others.size)]
    }

    /**
     * Decides whether the current wallpaper should change now. Returns true when it is missing,
     * when rotation is due, or when time-of-day matching is on and it no longer suits the period.
     */
    fun shouldChange(
        prefs: WallpaperPrefs,
        current: WallpaperEntry?,
        period: DayPeriod,
        now: Long,
        pool: List<WallpaperEntry>,
    ): Boolean {
        if (current == null) return true
        if (prefs.rotation.minutes > 0 && now - prefs.lastChangedAt >= prefs.rotation.minutes * 60_000L) return true
        // Only switch for time of day when something in the pool actually suits the period.
        if (prefs.matchTimeOfDay && !suits(current, period) && pool.any { suits(it, period) }) return true
        return false
    }
}
