package com.ambient.launcher.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Hand-written JSON mapping for [LauncherState]. Unknown or missing fields fall back to defaults,
 * so older files keep loading after new preferences are added.
 */
object StateJson {
    private const val VERSION = 1

    fun encode(state: LauncherState): String = JSONObject().apply {
        put("version", VERSION)
        put("locationDefaultAttempted", state.locationDefaultAttempted)
        state.location?.let { put("location", encodeLocation(it)) }
        put("prefs", encodePrefs(state.prefs))
    }.toString()

    fun decode(text: String): LauncherState {
        val o = JSONObject(text)
        // Earlier builds stored several profiles; keep the one that was active.
        val prefsJson = o.optJSONObject("prefs") ?: o.optJSONArray("profiles")?.let { arr ->
            val objs = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            objs.firstOrNull { it.optString("id") == o.optString("activeProfileId") } ?: objs.firstOrNull()
        }
        return LauncherState(
            prefs = prefsJson?.let(::decodePrefs) ?: Preferences(),
            location = o.optJSONObject("location")?.let(::decodeLocation),
            locationDefaultAttempted = o.optBoolean("locationDefaultAttempted", false),
        )
    }

    private fun encodeLocation(l: WeatherLocation) = JSONObject().apply {
        put("name", l.name)
        put("lat", l.latitude)
        put("lon", l.longitude)
        put("detail", l.detail)
        put("fromTimeZone", l.fromTimeZone)
    }

    private fun decodeLocation(o: JSONObject) = WeatherLocation(
        name = o.optString("name"),
        latitude = o.optDouble("lat"),
        longitude = o.optDouble("lon"),
        detail = o.optString("detail"),
        fromTimeZone = o.optBoolean("fromTimeZone"),
    )

    private fun encodePrefs(p: Preferences) = JSONObject().apply {
        put("dock", JSONArray(p.dock))
        put("dockExtra", JSONArray(p.dockExtra))
        put("dockSeeded", p.dockSeeded)
        put("knownApps", JSONArray(p.knownApps.toList()))
        put("hidden", JSONArray(p.hidden.toList()))
        put("wallpaper", JSONObject().apply {
            put("currentId", p.wallpaper.currentId ?: JSONObject.NULL)
            put("collection", p.wallpaper.collection.name)
            put("rotation", p.wallpaper.rotation.name)
            put("matchTimeOfDay", p.wallpaper.matchTimeOfDay)
            put("depthEffect", p.wallpaper.depthEffect)
            put("lastChangedAt", p.wallpaper.lastChangedAt)
        })
        put("appearance", JSONObject().apply {
            put("clockFormat", p.appearance.clockFormat.name)
            put("dateStyle", p.appearance.dateStyle.name)
            put("temperatureUnit", p.appearance.temperatureUnit.name)
            put("showWeather", p.appearance.showWeather)
            put("showKeepWatching", p.appearance.showKeepWatching)
            put("showAppNames", p.appearance.showAppNames)
            put("showNowPlaying", p.appearance.showNowPlaying)
            put("alternativeLayout", p.appearance.alternativeLayout)
            put("glass", p.appearance.glass.name)
            put("font", p.appearance.font.name)
            put("screensaverMinutes", p.appearance.screensaverMinutes)
            put("screensaverBackground", p.appearance.screensaverBackground.name)
        })
        put("history", JSONArray().apply {
            p.history.forEach { put(JSONObject().put("app", it.appKey).put("at", it.at)) }
        })
    }

    private fun decodePrefs(o: JSONObject): Preferences {
        val w = o.optJSONObject("wallpaper") ?: JSONObject()
        val a = o.optJSONObject("appearance") ?: JSONObject()
        val defaults = Appearance()
        val wDefaults = WallpaperPrefs()
        return Preferences(
            dock = o.optJSONArray("dock").strings(),
            dockExtra = o.optJSONArray("dockExtra").strings(),
            dockSeeded = o.optBoolean("dockSeeded", false),
            knownApps = o.optJSONArray("knownApps").strings().toSet(),
            hidden = o.optJSONArray("hidden").strings().toSet(),
            wallpaper = WallpaperPrefs(
                currentId = if (w.isNull("currentId")) null else w.optString("currentId").ifEmpty { null },
                collection = enumOr(w.optString("collection"), wDefaults.collection),
                rotation = enumOr(w.optString("rotation"), wDefaults.rotation),
                matchTimeOfDay = w.optBoolean("matchTimeOfDay", wDefaults.matchTimeOfDay),
                depthEffect = w.optBoolean("depthEffect", wDefaults.depthEffect),
                lastChangedAt = w.optLong("lastChangedAt", 0L),
            ),
            appearance = Appearance(
                clockFormat = enumOr(a.optString("clockFormat"), defaults.clockFormat),
                dateStyle = enumOr(a.optString("dateStyle"), defaults.dateStyle),
                temperatureUnit = enumOr(a.optString("temperatureUnit"), defaults.temperatureUnit),
                showWeather = a.optBoolean("showWeather", defaults.showWeather),
                showKeepWatching = a.optBoolean("showKeepWatching", defaults.showKeepWatching),
                showAppNames = a.optBoolean("showAppNames", defaults.showAppNames),
                showNowPlaying = a.optBoolean("showNowPlaying", defaults.showNowPlaying),
                alternativeLayout = a.optBoolean("alternativeLayout", defaults.alternativeLayout),
                glass = enumOr(a.optString("glass"), defaults.glass),
                font = enumOr(a.optString("font"), defaults.font),
                screensaverMinutes = a.optInt("screensaverMinutes", defaults.screensaverMinutes).coerceIn(0, 240),
                // Earlier builds stored an on/off "fade to black" instead.
                screensaverBackground = enumOr(
                    a.optString("screensaverBackground"),
                    if (a.optBoolean("screensaverFadeToBlack")) ScreensaverBackground.BLACK else defaults.screensaverBackground,
                ),
            ),
            history = o.optJSONArray("history")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let { LaunchRecord(it.optString("app"), it.optLong("at")) }
                }
            }.orEmpty(),
        )
    }

    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optString(it).ifEmpty { null } }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, fallback: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: fallback
}
