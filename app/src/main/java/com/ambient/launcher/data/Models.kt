package com.ambient.launcher.data

import java.util.Locale

enum class TemperatureUnit { AUTO, CELSIUS, FAHRENHEIT }

enum class ClockFormat { SYSTEM, H12, H24 }

/** Date line styles. SYSTEM is a short month and day in the locale's order ("Dec 14" in en-US). */
enum class DateStyle { SYSTEM, WEEKDAY_DAY_MONTH, WEEKDAY_MONTH_DAY, SHORT }

/** BLUR draws a cached blurred backdrop behind glass surfaces; TINT is a flat translucent fill. */
enum class GlassStyle { BLUR, TINT }

/** Typeface used for all text, including the clock. */
enum class FontChoice { DEFAULT, MONTSERRAT }

/** What the screensaver shows behind the clock; [dim] is how far the wallpaper fades to black (0..1). */
enum class ScreensaverBackground(val dim: Float) { WALLPAPER(0f), DIMMED(0.6f), BLACK(1f) }

enum class Rotation(val minutes: Long) { OFF(0), HOURLY(60), EVERY_3_HOURS(180), DAILY(1440) }

enum class WallpaperCollection { ALL, BUNDLED, IMPORTED }

data class WallpaperPrefs(
    val currentId: String? = null,
    val collection: WallpaperCollection = WallpaperCollection.ALL,
    val rotation: Rotation = Rotation.OFF,
    val matchTimeOfDay: Boolean = false,
    val depthEffect: Boolean = true,
    val lastChangedAt: Long = 0L,
)

data class Appearance(
    val clockFormat: ClockFormat = ClockFormat.SYSTEM,
    val dateStyle: DateStyle = DateStyle.SYSTEM,
    val temperatureUnit: TemperatureUnit = TemperatureUnit.AUTO,
    val showWeather: Boolean = true,
    val showKeepWatching: Boolean = true,
    val showAppNames: Boolean = true,
    val glass: GlassStyle = GlassStyle.BLUR,
    val font: FontChoice = FontChoice.DEFAULT,
    /** Minutes without input on the home screen before the screensaver starts; 0 = off. */
    val screensaverMinutes: Int = 5,
    /** Dimming the wallpaper also softens the clock (burn-in protection). */
    val screensaverBackground: ScreensaverBackground = ScreensaverBackground.WALLPAPER,
    /** Show what Spotify is playing (needs notification access). */
    val showNowPlaying: Boolean = true,
    val alternativeLayout: Boolean = false,
) {
    companion object {
        val SCREENSAVER_CHOICES = listOf(0, 1, 2, 5, 10, 15, 30)
    }
}

/** A launch performed from Ambient. This is launcher-level history only. */
data class LaunchRecord(val appKey: String, val at: Long)

/** Everything the user has configured in Ambient (single user, stored locally). */
data class Preferences(
    /** Ordered dock entries, as [com.ambient.launcher.apps.AppEntry.key]. */
    val dock: List<String> = emptyList(),
    val dockExtra: List<String> = emptyList(),
    /** False until the dock has been populated from installed apps for the first time. */
    val dockSeeded: Boolean = false,
    /** Apps already seen; anything new gets appended to the dock. */
    val knownApps: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
    val wallpaper: WallpaperPrefs = WallpaperPrefs(),
    val appearance: Appearance = Appearance(),
    val history: List<LaunchRecord> = emptyList(),
) {
    companion object {
        const val MAX_HISTORY = 40
    }
}

data class WeatherLocation(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val detail: String = "",
    /** True when the location was derived from the device time zone rather than chosen. */
    val fromTimeZone: Boolean = false,
)

data class LauncherState(
    val prefs: Preferences = Preferences(),
    val location: WeatherLocation? = null,
    /** Set once Ambient has tried to derive a default location from the time zone. */
    val locationDefaultAttempted: Boolean = false,
) {
    fun updatePrefs(transform: (Preferences) -> Preferences): LauncherState = copy(prefs = transform(prefs))

    companion object {
        fun initial() = LauncherState()
    }
}

fun TemperatureUnit.resolve(locale: Locale = Locale.getDefault()): TemperatureUnit = when (this) {
    TemperatureUnit.AUTO ->
        if (locale.country in setOf("US", "LR", "MM", "BS", "BZ", "KY", "PW")) TemperatureUnit.FAHRENHEIT
        else TemperatureUnit.CELSIUS
    else -> this
}
