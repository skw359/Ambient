package com.ambient.launcher.ui

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.graphics.Rect
import android.widget.Toast
import androidx.compose.runtime.staticCompositionLocalOf
import com.ambient.launcher.apps.AppEntry
import com.ambient.launcher.core.AppGraph
import com.ambient.launcher.data.Appearance
import com.ambient.launcher.data.DockOps
import com.ambient.launcher.data.WallpaperPrefs
import com.ambient.launcher.data.WeatherLocation
import com.ambient.launcher.media.WatchNextItem

val LocalGraph = staticCompositionLocalOf<AppGraph> { error("AppGraph not provided") }
val LocalActions = staticCompositionLocalOf<LauncherActions> { error("LauncherActions not provided") }

/** User intents from the UI, translated into repository and persistence calls. */
class LauncherActions(private val activity: Activity, private val graph: AppGraph) {
    private val store get() = graph.store

    fun launch(entry: AppEntry, sourceBounds: Rect? = null) {
        val options = sourceBounds?.takeIf { !it.isEmpty }?.let {
            ActivityOptions.makeScaleUpAnimation(activity.window.decorView, it.left, it.top, it.width(), it.height())
        }
        if (graph.apps.launch(activity, entry, options)) {
            store.updatePrefs { DockOps.recordLaunch(it, entry.key, System.currentTimeMillis()) }
        } else {
            toast("${entry.label} couldn't be opened")
        }
    }

    fun resume(item: WatchNextItem) {
        if (!graph.watchNext.resume(activity, item)) toast("Couldn't resume ${item.title}")
    }

    fun openNowPlaying() {
        if (!graph.nowPlaying.open(activity)) toast("Spotify couldn't be opened")
    }

    fun appInfo(entry: AppEntry) {
        if (!graph.apps.openAppInfo(activity, entry.packageName)) toast("App info isn't available on this device")
    }

    fun startIntent(intent: Intent): Boolean = try {
        activity.startActivity(intent)
        true
    } catch (e: Exception) {
        toast("Not available on this device")
        false
    }

    fun moveInDock(key: String, delta: Int) = store.updatePrefs { DockOps.updatePinned(it) { dock -> DockOps.move(dock, key, delta) } }
    fun addToDock(key: String) = store.updatePrefs {
        DockOps.updatePinned(it) { dock -> DockOps.add(dock, key, DockOps.capacity(it)) }.copy(hidden = it.hidden - key)
    }
    fun removeFromDock(key: String) = store.updatePrefs { DockOps.updatePinned(it) { dock -> DockOps.remove(dock, key) } }
    fun hide(key: String) = store.updatePrefs { DockOps.hide(it, key) }
    fun unhide(key: String) = store.updatePrefs { it.copy(hidden = it.hidden - key) }

    fun resetDock() = store.updatePrefs { it.copy(dockSeeded = false, dockExtra = emptyList(), knownApps = emptySet()) }

    fun clearHistory() = store.updatePrefs { it.copy(history = emptyList()) }

    fun updateAppearance(transform: (Appearance) -> Appearance) =
        store.updatePrefs { it.copy(appearance = transform(it.appearance)) }

    fun updateWallpaper(transform: (WallpaperPrefs) -> WallpaperPrefs) =
        store.updatePrefs { it.copy(wallpaper = transform(it.wallpaper)) }

    fun setLocation(location: WeatherLocation?) =
        store.launchUpdate { it.copy(location = location, locationDefaultAttempted = true) }

    fun useTimeZoneLocation() = store.launchUpdate { it.copy(location = null, locationDefaultAttempted = false) }

    fun requestWatchNextPermission() {
        if (activity.shouldShowRequestPermissionRationale(com.ambient.launcher.media.WatchNextRepository.PERMISSION) ||
            activity.checkSelfPermission(com.ambient.launcher.media.WatchNextRepository.PERMISSION) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            activity.requestPermissions(arrayOf(com.ambient.launcher.media.WatchNextRepository.PERMISSION), REQUEST_WATCH_NEXT)
        }
    }

    /** Asks the system to make Ambient the home app. Returns false when the firmware offers no dialog. */
    fun requestHomeRole(): Boolean {
        val intent = com.ambient.launcher.system.SystemShortcuts.homeRoleRequestIntent(activity) ?: return false
        return try {
            @Suppress("DEPRECATION")
            activity.startActivityForResult(intent, REQUEST_HOME_ROLE)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun toast(message: String) = Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()

    companion object {
        const val REQUEST_WATCH_NEXT = 11
        const val REQUEST_HOME_ROLE = 12
    }
}
