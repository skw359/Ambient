package com.ambient.launcher.weather

import android.content.Context
import android.util.Log
import com.ambient.launcher.core.Http
import com.ambient.launcher.data.LauncherStore
import com.ambient.launcher.data.WeatherLocation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

/**
 * Current conditions from Open-Meteo (no API key, no account). Results are cached on disk and
 * refreshed at most every [STALE_MS] while the home screen is visible; there is no background
 * polling. When offline, the last result is shown for up to [MAX_AGE_MS], then hidden.
 */
class WeatherRepository(
    private val context: Context,
    private val scope: CoroutineScope,
    private val store: LauncherStore,
) {
    private val cacheFile = File(context.filesDir, "weather_cache.json")
    private val mutex = Mutex()

    private val _weather = MutableStateFlow<WeatherSnapshot?>(null)
    /** Latest conditions for the configured location, or null when unknown or too old. */
    val weather: StateFlow<WeatherSnapshot?> = _weather

    init {
        scope.launch {
            val cached = withContext(Dispatchers.IO) { readCache() }
                ?.takeIf { System.currentTimeMillis() - it.fetchedAt < MAX_AGE_MS }
            if (_weather.value == null) _weather.value = cached
            store.state.filterNotNull()
                .map { Config(it.prefs.appearance.showWeather, it.location, it.locationDefaultAttempted) }
                .distinctUntilChanged()
                .collect { config ->
                    val current = _weather.value
                    if (!config.enabled || config.location == null || current?.matches(config.location) != true) {
                        _weather.value = null
                        refresh()
                    }
                }
        }
    }

    private data class Config(val enabled: Boolean, val location: WeatherLocation?, val locationDefaultAttempted: Boolean)

    private fun WeatherSnapshot.matches(l: WeatherLocation) =
        kotlin.math.abs(latitude - l.latitude) < 0.01 && kotlin.math.abs(longitude - l.longitude) < 0.01

    suspend fun refresh() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val state = store.state.value ?: return@withLock
            if (!state.prefs.appearance.showWeather) {
                _weather.value = null
                return@withLock
            }
            if (state.location == null && !state.locationDefaultAttempted) {
                resolveTimeZoneDefault()
                return@withLock // the location change re-triggers refresh
            }
            val loc = state.location ?: return@withLock
            val current = _weather.value
            if (current != null && current.matches(loc) &&
                System.currentTimeMillis() - current.fetchedAt < STALE_MS
            ) return@withLock
            try {
                val snapshot = fetch(loc)
                _weather.value = snapshot
                runCatching { cacheFile.writeText(encode(snapshot)) }
            } catch (e: Exception) {
                Log.i(TAG, "Weather unavailable: ${e.message}")
                val old = _weather.value
                if (old != null && System.currentTimeMillis() - old.fetchedAt > MAX_AGE_MS) _weather.value = null
            }
        }
    }

    private fun fetch(loc: WeatherLocation): WeatherSnapshot {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${loc.latitude}&longitude=${loc.longitude}" +
            "&current=temperature_2m,weather_code,is_day&daily=sunrise,sunset&timezone=auto&forecast_days=1"
        val o = JSONObject(Http.getText(url))
        val current = o.getJSONObject("current")
        val zone = runCatching { ZoneId.of(o.optString("timezone")) }.getOrDefault(ZoneId.systemDefault())
        val daily = o.optJSONObject("daily")
        fun dailyTime(name: String): Long? = daily?.optJSONArray(name)?.optString(0)?.takeIf { it.isNotEmpty() }?.let {
            runCatching { LocalDateTime.parse(it).atZone(zone).toInstant().toEpochMilli() }.getOrNull()
        }
        return WeatherSnapshot(
            temperatureC = current.getDouble("temperature_2m"),
            code = current.optInt("weather_code", 3),
            isDay = current.optInt("is_day", 1) == 1,
            sunrise = dailyTime("sunrise"),
            sunset = dailyTime("sunset"),
            fetchedAt = System.currentTimeMillis(),
            latitude = loc.latitude,
            longitude = loc.longitude,
        )
    }

    /** City search through Open-Meteo's geocoding API. */
    suspend fun search(query: String): List<WeatherLocation> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val lang = Locale.getDefault().language.ifEmpty { "en" }
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=" +
            URLEncoder.encode(query.trim(), "UTF-8") + "&count=8&language=$lang&format=json"
        val o = JSONObject(Http.getText(url))
        val arr = o.optJSONArray("results") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val r = arr.getJSONObject(i)
            WeatherLocation(
                name = r.getString("name"),
                latitude = r.getDouble("latitude"),
                longitude = r.getDouble("longitude"),
                detail = listOfNotNull(
                    r.optString("admin1").ifEmpty { null },
                    r.optString("country").ifEmpty { null },
                ).joinToString(", "),
            )
        }
    }

    /**
     * Derives a starting location from the device time zone (e.g. "America/New_York" -> New York),
     * so weather works without any setup. The user can change or disable it in Settings.
     */
    private suspend fun resolveTimeZoneDefault() {
        val city = cityFromTimeZone(TimeZone.getDefault().id)
        val found = city?.let { runCatching { search(it).firstOrNull() }.getOrNull() }
        store.update { s ->
            if (s.location != null) s.copy(locationDefaultAttempted = true)
            else s.copy(location = found?.copy(fromTimeZone = true), locationDefaultAttempted = found != null || city == null)
        }
    }

    private fun encode(s: WeatherSnapshot) = JSONObject()
        .put("t", s.temperatureC).put("c", s.code).put("d", s.isDay)
        .put("sr", s.sunrise ?: JSONObject.NULL).put("ss", s.sunset ?: JSONObject.NULL)
        .put("f", s.fetchedAt).put("lat", s.latitude).put("lon", s.longitude).toString()

    private fun readCache(): WeatherSnapshot? = runCatching {
        if (!cacheFile.exists()) return null
        val o = JSONObject(cacheFile.readText())
        WeatherSnapshot(
            temperatureC = o.getDouble("t"), code = o.getInt("c"), isDay = o.optBoolean("d", true),
            sunrise = if (o.isNull("sr")) null else o.optLong("sr"),
            sunset = if (o.isNull("ss")) null else o.optLong("ss"),
            fetchedAt = o.getLong("f"), latitude = o.getDouble("lat"), longitude = o.getDouble("lon"),
        )
    }.getOrNull()

    companion object {
        private const val TAG = "AmbientWeather"
        const val STALE_MS = 30 * 60_000L
        const val MAX_AGE_MS = 3 * 60 * 60_000L

        fun cityFromTimeZone(id: String): String? {
            val parts = id.split('/')
            if (parts.size < 2 || parts[0] in setOf("Etc", "SystemV", "US")) return null
            return parts.last().replace('_', ' ').takeIf { it.isNotBlank() }
        }
    }
}
