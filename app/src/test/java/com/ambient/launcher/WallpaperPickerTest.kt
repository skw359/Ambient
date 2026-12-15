package com.ambient.launcher

import com.ambient.launcher.data.Rotation
import com.ambient.launcher.data.WallpaperCollection
import com.ambient.launcher.data.WallpaperPrefs
import com.ambient.launcher.wallpaper.DayPeriod
import com.ambient.launcher.wallpaper.WallpaperEntry
import com.ambient.launcher.wallpaper.WallpaperPicker
import com.ambient.launcher.wallpaper.WallpaperSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class WallpaperPickerTest {
    private fun bundled(id: String, vararg p: DayPeriod) =
        WallpaperEntry(id, id, "", p.toSet(), WallpaperSource.Asset("$id.jpg", null))

    private fun imported(id: String) = WallpaperEntry(id, id, "", emptySet(), WallpaperSource.UserFile(File("$id.jpg")))

    private val day = bundled("day", DayPeriod.DAY)
    private val dusk = bundled("dusk", DayPeriod.DUSK)
    private val night = bundled("night", DayPeriod.NIGHT, DayPeriod.DAWN)
    private val mine = imported("mine")
    private val all = listOf(day, dusk, night, mine)

    @Test
    fun periodsFollowSunriseAndSunset() {
        val rise = 7 * 60
        val set = 17 * 60
        assertEquals(DayPeriod.NIGHT, WallpaperPicker.periodAt(3 * 60, rise, set))
        assertEquals(DayPeriod.DAWN, WallpaperPicker.periodAt(7 * 60, rise, set))
        assertEquals(DayPeriod.DAY, WallpaperPicker.periodAt(12 * 60, rise, set))
        assertEquals(DayPeriod.DUSK, WallpaperPicker.periodAt(17 * 60, rise, set))
        assertEquals(DayPeriod.NIGHT, WallpaperPicker.periodAt(21 * 60, rise, set))
        // Defaults when sun times are unknown.
        assertEquals(DayPeriod.DAY, WallpaperPicker.periodAt(13 * 60))
    }

    @Test
    fun collectionsFilterButNeverComeBackEmpty() {
        assertEquals(listOf(day, dusk, night), WallpaperPicker.inCollection(all, WallpaperCollection.BUNDLED))
        assertEquals(listOf(mine), WallpaperPicker.inCollection(all, WallpaperCollection.IMPORTED))
        val onlyBundled = listOf(day, dusk)
        assertEquals(onlyBundled, WallpaperPicker.inCollection(onlyBundled, WallpaperCollection.IMPORTED))
    }

    @Test
    fun pickPrefersSuitableAndAvoidsCurrent() {
        repeat(20) { seed ->
            val pick = WallpaperPicker.pick(all, currentId = "dusk", period = DayPeriod.DUSK, random = Random(seed))!!
            // "mine" has no period so it suits any time; "dusk" is current.
            assertTrue(pick.id in setOf("mine"))
        }
        repeat(20) { seed ->
            assertNotEquals("day", WallpaperPicker.pick(all, "day", null, Random(seed))!!.id)
        }
    }

    @Test
    fun rotationIsDueAfterItsInterval() {
        val prefs = WallpaperPrefs(currentId = "day", rotation = Rotation.HOURLY, lastChangedAt = 0L)
        assertFalse(WallpaperPicker.shouldChange(prefs, day, DayPeriod.DAY, 59 * 60_000L, all))
        assertTrue(WallpaperPicker.shouldChange(prefs, day, DayPeriod.DAY, 60 * 60_000L, all))
    }

    @Test
    fun timeOfDayOnlySwitchesWhenSomethingSuits() {
        val prefs = WallpaperPrefs(currentId = "day", matchTimeOfDay = true)
        assertTrue(WallpaperPicker.shouldChange(prefs, day, DayPeriod.NIGHT, 0L, all))
        // Nothing in this pool suits night: keep the current wallpaper instead of churning.
        assertFalse(WallpaperPicker.shouldChange(prefs, day, DayPeriod.NIGHT, 0L, listOf(day, dusk)))
    }

    @Test
    fun missingCurrentAlwaysChanges() {
        assertTrue(WallpaperPicker.shouldChange(WallpaperPrefs(), null, DayPeriod.DAY, 0L, all))
    }
}
