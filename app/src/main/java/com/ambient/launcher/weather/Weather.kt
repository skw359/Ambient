package com.ambient.launcher.weather

import com.ambient.launcher.data.TemperatureUnit
import kotlin.math.roundToInt

enum class WeatherKind { CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, DRIZZLE, RAIN, SNOW, THUNDER }

data class WeatherSnapshot(
    val temperatureC: Double,
    val code: Int,
    val isDay: Boolean,
    /** Epoch millis of today's sunrise/sunset at the location, when provided. */
    val sunrise: Long?,
    val sunset: Long?,
    val fetchedAt: Long,
    val latitude: Double,
    val longitude: Double,
) {
    val kind: WeatherKind get() = WeatherCodes.kind(code)
    val condition: String get() = WeatherCodes.describe(code)

    fun temperature(unit: TemperatureUnit): String {
        val v = if (unit == TemperatureUnit.FAHRENHEIT) temperatureC * 9 / 5 + 32 else temperatureC
        return "${v.roundToInt()}°"
    }
}

/** WMO weather interpretation codes, as returned by Open-Meteo. */
object WeatherCodes {
    fun kind(code: Int): WeatherKind = when (code) {
        0, 1 -> WeatherKind.CLEAR
        2 -> WeatherKind.PARTLY_CLOUDY
        3 -> WeatherKind.CLOUDY
        45, 48 -> WeatherKind.FOG
        51, 53, 55, 56, 57 -> WeatherKind.DRIZZLE
        61, 63, 65, 66, 67, 80, 81, 82 -> WeatherKind.RAIN
        71, 73, 75, 77, 85, 86 -> WeatherKind.SNOW
        95, 96, 99 -> WeatherKind.THUNDER
        else -> WeatherKind.CLOUDY
    }

    fun describe(code: Int): String = when (code) {
        0 -> "Clear"
        1 -> "Mainly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing drizzle"
        61 -> "Light rain"
        63 -> "Rain"
        65 -> "Heavy rain"
        66, 67 -> "Freezing rain"
        71 -> "Light snow"
        73 -> "Snow"
        75 -> "Heavy snow"
        77 -> "Snow grains"
        80, 81 -> "Showers"
        82 -> "Heavy showers"
        85, 86 -> "Snow showers"
        95 -> "Thunderstorms"
        96, 99 -> "Thunderstorms with hail"
        else -> "Cloudy"
    }
}
