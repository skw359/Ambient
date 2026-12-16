package com.ambient.launcher.core

import android.content.Context
import com.ambient.launcher.apps.AppRepository
import com.ambient.launcher.apps.IconCache
import com.ambient.launcher.data.DockOps
import com.ambient.launcher.data.LauncherStore
import com.ambient.launcher.media.NowPlayingRepository
import com.ambient.launcher.media.WatchNextRepository
import com.ambient.launcher.wallpaper.WallpaperCatalog
import com.ambient.launcher.wallpaper.WallpaperController
import com.ambient.launcher.wallpaper.WallpaperLoader
import com.ambient.launcher.weather.WeatherRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * Process-wide object graph (manual dependency injection). Everything is created once when the
 * process starts; a launcher process normally lives for as long as the device is on.
 */
class AppGraph(context: Context) {
    val appContext: Context = context.applicationContext
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val store = LauncherStore(appContext, scope)
    val apps = AppRepository(appContext, scope)
    val icons = IconCache(appContext)
    val weather = WeatherRepository(appContext, scope, store)
    val watchNext = WatchNextRepository(appContext, scope)
    val nowPlaying = NowPlayingRepository(appContext, scope)
    val wallpapers = WallpaperController(
        scope = scope,
        store = store,
        catalog = WallpaperCatalog(appContext, scope),
        loader = WallpaperLoader(appContext),
        weather = weather.weather,
    )

    private val _homePresses = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Emits when the Home button is pressed while Ambient is already the foreground home. */
    val homePresses: SharedFlow<Unit> = _homePresses

    fun onHomePressed() {
        _homePresses.tryEmit(Unit)
    }

    init {
        // Seed the dock on first run and append newly installed apps.
        scope.launch {
            combine(store.state.filterNotNull(), apps.apps.filterNotNull()) { state, list -> state to list }
                .collect { (state, list) ->
                    val installed = list.map { it.toInstalled() }
                    if (DockOps.reconcile(state.prefs, installed) !== state.prefs) {
                        store.update { s -> s.updatePrefs { DockOps.reconcile(it, installed) } }
                    }
                }
        }
        scope.launch {
            apps.removedPackages.collect { pkg ->
                icons.invalidate(pkg)
                store.update { s -> s.updatePrefs { DockOps.forgetPackage(it, pkg) } }
            }
        }
        scope.launch { apps.changedPackages.collect { icons.invalidate(it) } }
    }
}
