package com.ambient.launcher

import com.ambient.launcher.data.Appearance
import com.ambient.launcher.data.ClockFormat
import com.ambient.launcher.data.DateStyle
import com.ambient.launcher.data.FontChoice
import com.ambient.launcher.data.GlassStyle
import com.ambient.launcher.data.LaunchRecord
import com.ambient.launcher.data.LauncherState
import com.ambient.launcher.data.Preferences
import com.ambient.launcher.data.Rotation
import com.ambient.launcher.data.ScreensaverBackground
import com.ambient.launcher.data.StateJson
import com.ambient.launcher.data.TemperatureUnit
import com.ambient.launcher.data.WallpaperCollection
import com.ambient.launcher.data.WallpaperPrefs
import com.ambient.launcher.data.WeatherLocation
import org.junit.Assert.assertEquals
import org.junit.Test

class StateJsonTest {
    @Test
    fun nowPlayingSettingRoundTripsAndDefaultsOn() {
        val off = LauncherState().updatePrefs { it.copy(appearance = it.appearance.copy(showNowPlaying = false)) }
        assertEquals(false, StateJson.decode(StateJson.encode(off)).prefs.appearance.showNowPlaying)
        assertEquals(true, StateJson.decode("{}").prefs.appearance.showNowPlaying)
    }

    @Test
    fun alternativeLayoutRoundTripsAndDefaultsOff() {
        val on = LauncherState().updatePrefs { it.copy(appearance = it.appearance.copy(alternativeLayout = true)) }
        assertEquals(true, StateJson.decode(StateJson.encode(on)).prefs.appearance.alternativeLayout)
        assertEquals(false, StateJson.decode("{}").prefs.appearance.alternativeLayout)
    }

    @Test
    fun roundTripsEveryField() {
        val state = LauncherState(
            prefs = Preferences(
                dock = listOf("a/.A", "b/.B"),
                dockExtra = listOf("d/.D"),
                dockSeeded = true,
                knownApps = setOf("a/.A", "b/.B", "c/.C"),
                hidden = setOf("c/.C"),
                wallpaper = WallpaperPrefs("teide", WallpaperCollection.IMPORTED, Rotation.DAILY, true, false, 1234L),
                appearance = Appearance(ClockFormat.H24, DateStyle.SHORT, TemperatureUnit.FAHRENHEIT, false, false, false, GlassStyle.TINT, FontChoice.MONTSERRAT, screensaverMinutes = 15, screensaverBackground = ScreensaverBackground.DIMMED),
                history = listOf(LaunchRecord("a/.A", 99L)),
            ),
            location = WeatherLocation("Riverside", 33.95, -117.39, "California, United States", fromTimeZone = false),
            locationDefaultAttempted = true,
        )
        assertEquals(state, StateJson.decode(StateJson.encode(state)))
    }

    @Test
    fun missingFieldsFallBackToDefaults() {
        val decoded = StateJson.decode("""{"version":1,"prefs":{"dock":["x/.X"]}}""")
        assertEquals(listOf("x/.X"), decoded.prefs.dock)
        assertEquals(WallpaperPrefs(), decoded.prefs.wallpaper)
        assertEquals(Appearance(), decoded.prefs.appearance)
        assertEquals(null, decoded.location)
    }

    @Test
    fun unknownEnumValuesFallBackToDefaults() {
        val decoded = StateJson.decode("""{"prefs":{"appearance":{"clockFormat":"H36","glass":"CHROME"}}}""")
        assertEquals(ClockFormat.SYSTEM, decoded.prefs.appearance.clockFormat)
        assertEquals(GlassStyle.BLUR, decoded.prefs.appearance.glass)
    }

    @Test
    fun migratesTheActiveProfileFromMultiProfileFiles() {
        val legacy = """
            {"version":1,"activeProfileId":"p2","profiles":[
              {"id":"p1","name":"Person 1","dock":["one/.A"]},
              {"id":"p2","name":"Person 2","dock":["two/.B"],"wallpaper":{"currentId":"mayon"}}
            ]}
        """.trimIndent()
        val decoded = StateJson.decode(legacy)
        assertEquals(listOf("two/.B"), decoded.prefs.dock)
        assertEquals("mayon", decoded.prefs.wallpaper.currentId)
    }

    @Test
    fun migratesFadeToBlackToScreensaverBackground() {
        fun decode(appearance: String) =
            StateJson.decode("""{"prefs":{"appearance":$appearance}}""").prefs.appearance.screensaverBackground
        assertEquals(ScreensaverBackground.BLACK, decode("""{"screensaverFadeToBlack":true}"""))
        assertEquals(ScreensaverBackground.WALLPAPER, decode("""{"screensaverFadeToBlack":false}"""))
    }

    @Test
    fun emptyDocumentGivesInitialState() {
        assertEquals(LauncherState.initial(), StateJson.decode("{}"))
    }
}
