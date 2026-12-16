package com.ambient.launcher

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.IntSize
import com.ambient.launcher.ui.HomeRoot
import com.ambient.launcher.ui.LauncherActions
import com.ambient.launcher.ui.LocalActions
import com.ambient.launcher.ui.LocalGraph
import com.ambient.launcher.ui.theme.AmbientCanvas

/**
 * The home activity. It is declared as both a HOME and a LEANBACK_LAUNCHER activity, so it can be
 * opened from the stock launcher's app list even where firmware does not allow replacing the home
 * app. It is singleTask and handles every configuration change itself so it is never recreated.
 */
class MainActivity : ComponentActivity() {
    private val graph get() = application.graph
    private lateinit var actions: LauncherActions

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        graph.wallpapers.screenSize.value = windowSizePx()
        actions = LauncherActions(this, graph)
        setContent {
            CompositionLocalProvider(LocalGraph provides graph, LocalActions provides actions) {
                AmbientCanvas { HomeRoot() }
            }
        }
        // The wallpaper layer covers the whole window (black until the first image is decoded), so
        // the window background fill is redundant overdraw after the first frame.
        window.decorView.post { window.setBackgroundDrawable(null) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME) || intent.action == Intent.ACTION_MAIN) graph.onHomePressed()
    }

    override fun onResume() {
        super.onResume()
        graph.apps.refreshIfStale()
        graph.watchNext.start()
        graph.nowPlaying.start()
        graph.wallpapers.catalog.rescan()
    }

    override fun onPause() {
        super.onPause()
        graph.watchNext.stop()
        graph.nowPlaying.stop()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        graph.wallpapers.screenSize.value = windowSizePx()
    }

    @Deprecated("Needed for the HOME-role and runtime permission results on API < 33 flows")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        graph.watchNext.onPermissionResult()
    }

    private fun windowSizePx(): IntSize = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val b = windowManager.currentWindowMetrics.bounds
        IntSize(b.width(), b.height())
    } else {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(dm)
        IntSize(dm.widthPixels, dm.heightPixels)
    }
}
