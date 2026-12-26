package com.ambient.launcher

import com.ambient.launcher.data.ClockFormat
import com.ambient.launcher.data.DateStyle
import com.ambient.launcher.data.TemperatureUnit
import com.ambient.launcher.data.resolve
import com.ambient.launcher.ui.home.TimeText
import com.ambient.launcher.weather.WeatherCodes
import com.ambient.launcher.weather.WeatherKind
import com.ambient.launcher.weather.WeatherRepository
import com.ambient.launcher.weather.WeatherSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

class WeatherAndTimeTest {
    @Test
    fun wmoCodesMapToKinds() {
        assertEquals(WeatherKind.CLEAR, WeatherCodes.kind(0))
        assertEquals(WeatherKind.PARTLY_CLOUDY, WeatherCodes.kind(2))
        assertEquals(WeatherKind.FOG, WeatherCodes.kind(45))
        assertEquals(WeatherKind.RAIN, WeatherCodes.kind(63))
        assertEquals(WeatherKind.SNOW, WeatherCodes.kind(75))
        assertEquals(WeatherKind.THUNDER, WeatherCodes.kind(95))
        assertEquals(WeatherKind.CLOUDY, WeatherCodes.kind(12345))
        assertEquals("Partly cloudy", WeatherCodes.describe(2))
    }

    @Test
    fun temperatureFormatsInBothUnits() {
        val w = WeatherSnapshot(24.2, 2, true, null, null, 0L, 0.0, 0.0)
        assertEquals("24°", w.temperature(TemperatureUnit.CELSIUS))
        assertEquals("76°", w.temperature(TemperatureUnit.FAHRENHEIT))
    }

    @Test
    fun automaticUnitFollowsCountry() {
        assertEquals(TemperatureUnit.FAHRENHEIT, TemperatureUnit.AUTO.resolve(Locale.US))
        assertEquals(TemperatureUnit.CELSIUS, TemperatureUnit.AUTO.resolve(Locale.UK))
        assertEquals(TemperatureUnit.CELSIUS, TemperatureUnit.CELSIUS.resolve(Locale.US))
    }

    @Test
    fun timeZoneCityDerivation() {
        assertEquals("New York", WeatherRepository.cityFromTimeZone("America/New_York"))
        assertEquals("Buenos Aires", WeatherRepository.cityFromTimeZone("America/Argentina/Buenos_Aires"))
        assertNull(WeatherRepository.cityFromTimeZone("UTC"))
        assertNull(WeatherRepository.cityFromTimeZone("Etc/GMT+5"))
    }

    @Test
    fun clockFormatsWithoutLeadingZeroOrSuffix() {
        val tz = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            val t = LocalDateTime.of(2026, 11, 30, 16, 48).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
            assertEquals("4:48", TimeText.clock(t, ClockFormat.H12, system24h = true))
            assertEquals("16:48", TimeText.clock(t, ClockFormat.H24, system24h = false))
            assertEquals("16:48", TimeText.clock(t, ClockFormat.SYSTEM, system24h = true))
            val midnight = LocalDateTime.of(2026, 11, 30, 0, 5).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
            assertEquals("12:05", TimeText.clock(midnight, ClockFormat.H12, system24h = false))
        } finally {
            TimeZone.setDefault(tz)
        }
    }

    @Test
    fun remainingTimeRoundsUpToWholeMinutes() {
        assertEquals("18 min left", TimeText.remaining(18 * 60_000L))
        assertEquals("1 min left", TimeText.remaining(5_000L))
        assertEquals("1 min left", TimeText.remaining(0L))
        assertEquals("2 hr left", TimeText.remaining(120 * 60_000L))
        assertEquals("1 hr 15 min left", TimeText.remaining(74 * 60_000L + 1))
    }

    @Test
    fun statusDateKeepsTheChosenWeekdayStyle() {
        val now = LocalDateTime.of(2026, 12, 25, 12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals("Friday 25 December", TimeText.dateWithWeekday(now, DateStyle.WEEKDAY_DAY_MONTH, Locale.US))
        assertEquals("Friday, December 25", TimeText.dateWithWeekday(now, DateStyle.WEEKDAY_MONTH_DAY, Locale.US))
    }
}
