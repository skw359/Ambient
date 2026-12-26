package com.ambient.launcher.apps

import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.ambient.launcher.data.InstalledApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** A launchable activity. [key] ("package/activity") is what preferences store. */
data class AppEntry(
    val key: String,
    val packageName: String,
    val activityName: String,
    val label: String,
    val leanback: Boolean,
    val system: Boolean,
    /** Changes whenever the package is updated; used to invalidate cached icon tiles. */
    val versionStamp: Long,
) {
    val component get() = ComponentName(packageName, activityName)
    fun toInstalled() = InstalledApp(key, packageName, label, leanback, system)
}

/**
 * Discovers launchable apps through PackageManager (Leanback and standard launcher activities,
 * visible through the manifest's <queries>), keeps the list current through package broadcasts,
 * and caches the last list on disk so the dock can render before PackageManager answers.
 */
class AppRepository(private val context: Context, private val scope: CoroutineScope) {
    private val pm = context.packageManager
    private val cacheFile = File(context.filesDir, "apps_cache.json")

    private val _apps = MutableStateFlow<List<AppEntry>?>(null)
    val apps: StateFlow<List<AppEntry>?> = _apps

    private val _removedPackages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** Packages that were fully uninstalled (not replaced). */
    val removedPackages: SharedFlow<String> = _removedPackages

    private val _changedPackages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val changedPackages: SharedFlow<String> = _changedPackages

    private var refreshJob: Job? = null
    private var lastRefresh = 0L

    @Volatile
    private var cacheOutdated = false

    /** Labels by app version and locale: reading one opens that app's resources, which is slow. */
    private val labels = ConcurrentHashMap<String, String>()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val pkg = intent.data?.schemeSpecificPart ?: return
            val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
            when (intent.action) {
                Intent.ACTION_PACKAGE_FULLY_REMOVED -> {
                    refreshJob?.cancel()
                    cacheOutdated = true
                    _apps.update { list -> list?.filterNot { it.packageName == pkg } }
                    _removedPackages.tryEmit(pkg)
                }
                // During an update the package briefly disappears; wait for the ADDED/REPLACED.
                Intent.ACTION_PACKAGE_REMOVED -> if (replacing) return
            }
            _changedPackages.tryEmit(pkg)
            refresh(debounceMs = 400)
        }
    }

    init {
        scope.launch(Dispatchers.IO) {
            readCache()?.let { cached -> if (_apps.value == null) _apps.value = cached }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_FULLY_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
        }
        refresh()
    }

    /** Re-queries PackageManager unless that happened within [minIntervalMs] or is under way. */
    fun refreshIfStale(minIntervalMs: Long = 30_000) {
        if (refreshJob?.isActive == true) return
        if (System.currentTimeMillis() - lastRefresh > minIntervalMs) refresh()
    }

    fun refresh(debounceMs: Long = 0) {
        refreshJob?.cancel()
        refreshJob = scope.launch(Dispatchers.IO) {
            if (debounceMs > 0) delay(debounceMs)
            val list = try {
                query()
            } catch (e: RuntimeException) {
                Log.w(TAG, "App query failed", e)
                return@launch
            }
            ensureActive()
            lastRefresh = System.currentTimeMillis()
            if (list != _apps.value) {
                cacheOutdated = true
                _apps.value = list
            }
            if (cacheOutdated) {
                writeCache(list)
                cacheOutdated = false
            }
        }
    }

    private fun query(): List<AppEntry> {
        val self = context.packageName
        val locales = context.resources.configuration.locales.toLanguageTags()
        val byPackage = LinkedHashMap<String, AppEntry>()
        fun collect(category: String, leanback: Boolean) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            for (ri in pm.queryIntentActivities(intent, 0)) {
                val ai = ri.activityInfo ?: continue
                if (ai.packageName == self || !ai.enabled || !ai.exported) continue
                if (byPackage.containsKey(ai.packageName)) continue // prefer the Leanback entry
                val appInfo = ai.applicationInfo
                val stamp = try {
                    pm.getPackageInfo(ai.packageName, 0).lastUpdateTime
                } catch (e: PackageManager.NameNotFoundException) {
                    0L
                }
                byPackage[ai.packageName] = AppEntry(
                    key = "${ai.packageName}/${ai.name}",
                    packageName = ai.packageName,
                    activityName = ai.name,
                    label = labels.getOrPut("${ai.packageName}/${ai.name}|$stamp|$locales") {
                        ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { ai.packageName }
                    },
                    leanback = leanback,
                    system = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0 &&
                        (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0,
                    versionStamp = stamp,
                )
            }
        }
        collect(Intent.CATEGORY_LEANBACK_LAUNCHER, leanback = true)
        collect(Intent.CATEGORY_LAUNCHER, leanback = false)
        return byPackage.values.sortedBy { it.label.lowercase() }
    }

    /** Launches [entry]; returns false (and logs) when the activity cannot be started. */
    fun launch(activityContext: Context, entry: AppEntry, options: ActivityOptions? = null): Boolean {
        val category = if (entry.leanback) Intent.CATEGORY_LEANBACK_LAUNCHER else Intent.CATEGORY_LAUNCHER
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(category)
            .setComponent(entry.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return try {
            activityContext.startActivity(intent, options?.toBundle())
            true
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Launch failed for ${entry.key}", e)
            fallbackLaunch(activityContext, entry.packageName)
        } catch (e: SecurityException) {
            Log.w(TAG, "Launch refused for ${entry.key}", e)
            fallbackLaunch(activityContext, entry.packageName)
        }
    }

    private fun fallbackLaunch(activityContext: Context, packageName: String): Boolean {
        val intent = pm.getLeanbackLaunchIntentForPackage(packageName)
            ?: pm.getLaunchIntentForPackage(packageName)
            ?: return false
        return try {
            activityContext.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: RuntimeException) {
            false
        }
    }

    fun openAppInfo(activityContext: Context, packageName: String): Boolean = try {
        activityContext.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    } catch (e: RuntimeException) {
        false
    }

    private suspend fun writeCache(list: List<AppEntry>) = withContext(Dispatchers.IO) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("p", it.packageName).put("a", it.activityName).put("l", it.label)
                    .put("lb", it.leanback).put("s", it.system).put("v", it.versionStamp),
            )
        }
        runCatching {
            val tmp = File(cacheFile.path + ".tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(cacheFile)
        }
    }

    private fun readCache(): List<AppEntry>? = runCatching {
        if (!cacheFile.exists()) return null
        val arr = JSONArray(cacheFile.readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val p = o.getString("p")
            val a = o.getString("a")
            AppEntry("$p/$a", p, a, o.getString("l"), o.optBoolean("lb"), o.optBoolean("s"), o.optLong("v"))
        }
    }.getOrNull()

    companion object {
        private const val TAG = "AmbientApps"
    }
}
