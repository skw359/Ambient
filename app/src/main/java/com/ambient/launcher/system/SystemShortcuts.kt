package com.ambient.launcher.system

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.os.Build
import android.provider.Settings

data class SystemShortcut(val id: String, val title: String, val intent: Intent)

/**
 * Platform integrations that are shown only when the device actually resolves them. Nothing here
 * requires privileged permissions; unsupported entries are simply omitted.
 */
object SystemShortcuts {
    private val candidates = listOf(
        "settings" to ("Android TV settings" to Settings.ACTION_SETTINGS),
        "home" to ("Default home app" to Settings.ACTION_HOME_SETTINGS),
        "network" to ("Network & internet" to Settings.ACTION_WIFI_SETTINGS),
        "bluetooth" to ("Remotes & accessories" to Settings.ACTION_BLUETOOTH_SETTINGS),
        "display" to ("Display & sound" to "android.settings.DISPLAY_SETTINGS"),
        "apps" to ("Apps" to Settings.ACTION_APPLICATION_SETTINGS),
        "datetime" to ("Date & time" to Settings.ACTION_DATE_SETTINGS),
        "accessibility" to ("Accessibility" to Settings.ACTION_ACCESSIBILITY_SETTINGS),
    )

    fun settings(context: Context): List<SystemShortcut> {
        val pm = context.packageManager
        val seen = HashSet<String>()
        return candidates.mapNotNull { (id, pair) ->
            val (title, action) = pair
            val component = resolveExplicit(pm, Intent(action)) ?: return@mapNotNull null
            // Several actions can land on the same screen; list it once.
            if (!seen.add(component.flattenToString())) return@mapNotNull null
            SystemShortcut(id, title, Intent(action).setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /**
     * Picks one concrete activity so the system never shows a chooser: skips TV "stub" activities
     * that only exist to satisfy CTS, then takes the highest-priority match.
     */
    private fun resolveExplicit(pm: PackageManager, intent: Intent): android.content.ComponentName? =
        pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .filter { ri ->
                val ai = ri.activityInfo
                ai.exported && ai.packageName != "com.android.tv.frameworkpackagestubs" && !ai.name.contains("Stub")
            }
            .maxByOrNull { it.priority }
            ?.activityInfo?.let { android.content.ComponentName(it.packageName, it.name) }

    /**
     * HDMI (and other hardware passthrough) inputs, opened through the system's TV app. Streaming
     * sticks such as Chromecast with Google TV have no inputs, so this is usually empty there.
     */
    fun inputs(context: Context): List<SystemShortcut> {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_LIVE_TV)) return emptyList()
        val tim = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager ?: return emptyList()
        val pm = context.packageManager
        return runCatching { tim.tvInputList }.getOrDefault(emptyList())
            .filter { it.isPassthroughInput && !it.isHidden(context) }
            .mapNotNull { info ->
                val intent = Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(info.id))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (pm.resolveActivity(intent, 0) == null) return@mapNotNull null
                val label = info.loadCustomLabel(context)?.toString() ?: info.loadLabel(context).toString()
                val prefix = if (info.type == TvInputInfo.TYPE_HDMI) "HDMI · " else ""
                SystemShortcut("input:${info.id}", prefix + label, intent)
            }
    }

    fun currentHomePackage(context: Context): String? =
        context.packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY,
        )?.activityInfo?.packageName

    fun isDefaultHome(context: Context) = currentHomePackage(context) == context.packageName

    /**
     * RoleManager's request dialog for the HOME role (API 29+). Google TV firmware may not show
     * it; scripts/set-default-launcher.ps1 documents the ADB alternative.
     */
    fun homeRoleRequestIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val rm = context.getSystemService(RoleManager::class.java) ?: return null
        if (!rm.isRoleAvailable(RoleManager.ROLE_HOME) || rm.isRoleHeld(RoleManager.ROLE_HOME)) return null
        return rm.createRequestRoleIntent(RoleManager.ROLE_HOME)
    }
}
