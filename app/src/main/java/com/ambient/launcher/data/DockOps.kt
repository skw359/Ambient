package com.ambient.launcher.data

/** Minimal description of an installed app, as needed by the pure dock logic. */
data class InstalledApp(
    val key: String,
    val packageName: String,
    val label: String,
    val leanback: Boolean,
    val system: Boolean,
)

/**
 * Pure dock and prefs operations. Kept free of Android types so they can be unit-tested.
 *
 * Dock entries are never pruned because an app is momentarily missing (for example while it is
 * being updated); the UI simply skips entries that are not installed. Entries are removed only
 * when the user removes them or the package is fully uninstalled ([forgetPackage]).
 */
object DockOps {
    /** The dock holds at most this many apps; everything else lives in the All apps screen. */
    const val MAX_DOCK_SIZE = 6

    const val MAX_ALTERNATIVE_DOCK_SIZE = 12

    /** System utilities that Ambient already exposes elsewhere (settings) or that are launchers. */
    private val utilityPackages = setOf(
        "com.android.tv.settings",
        "com.google.android.apps.tv.launcherx",
        "com.google.android.tvlauncher",
        "com.google.android.tungsten.setupwraith",
        "com.google.android.play.games",
        "com.android.vending",
        "com.ambient.launcher",
    )

    fun isUtility(packageName: String) = packageName in utilityPackages

    /**
     * First-run dock: TV apps the user installed come first, then preinstalled TV apps, each
     * group alphabetical. Utilities are left in the all-apps drawer.
     */
    fun seed(installed: List<InstalledApp>, hidden: Set<String> = emptySet(), max: Int = MAX_DOCK_SIZE): List<String> =
        installed.asSequence()
            .filter { it.leanback && !isUtility(it.packageName) && it.key !in hidden }
            .sortedWith(compareBy<InstalledApp>({ it.system }, { it.label.lowercase() }))
            .map { it.key }
            .take(max)
            .toList()

    /**
     * Seeds the dock on first use, trims a dock saved before the [MAX_DOCK_SIZE] limit, and adds
     * newly installed TV apps while there is room (otherwise they are only in All apps). Returns
     * the same instance when nothing changed so callers can skip a write.
     */
    fun reconcile(prefs: Preferences, installed: List<InstalledApp>): Preferences {
        if (installed.isEmpty()) return prefs
        val keys = installed.map { it.key }.toSet()
        if (!prefs.dockSeeded) {
            return prefs.copy(dock = seed(installed, prefs.hidden), dockSeeded = true, knownApps = keys)
        }
        val trimmed = prefs.dock.take(MAX_DOCK_SIZE)
        val fresh = installed.filter { it.key !in prefs.knownApps }
        if (fresh.isEmpty()) return if (trimmed.size == prefs.dock.size) prefs else prefs.copy(dock = trimmed)
        val additions = fresh
            .filter { it.leanback && !isUtility(it.packageName) && it.key !in trimmed }
            .sortedBy { it.label.lowercase() }
            .map { it.key }
        return prefs.copy(dock = (trimmed + additions).take(MAX_DOCK_SIZE), knownApps = prefs.knownApps + keys)
    }

    fun capacity(prefs: Preferences) =
        if (prefs.appearance.alternativeLayout) MAX_ALTERNATIVE_DOCK_SIZE else MAX_DOCK_SIZE

    fun pinned(prefs: Preferences): List<String> =
        if (prefs.appearance.alternativeLayout) (prefs.dock + prefs.dockExtra).distinct() else prefs.dock

    fun updatePinned(prefs: Preferences, transform: (List<String>) -> List<String>): Preferences {
        val next = transform(pinned(prefs))
        return if (prefs.appearance.alternativeLayout) {
            prefs.copy(dock = next.take(MAX_DOCK_SIZE), dockExtra = next.drop(MAX_DOCK_SIZE))
        } else {
            prefs.copy(dock = next)
        }
    }

    fun hide(prefs: Preferences, key: String): Preferences =
        prefs.copy(hidden = prefs.hidden + key, dock = prefs.dock - key, dockExtra = prefs.dockExtra - key)

    fun move(dock: List<String>, key: String, delta: Int): List<String> {
        val from = dock.indexOf(key)
        if (from < 0) return dock
        val to = (from + delta).coerceIn(0, dock.lastIndex)
        if (to == from) return dock
        return dock.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** Adds [key] to the end of the dock; when the dock is full it takes the last app's place. */
    fun add(dock: List<String>, key: String, max: Int = MAX_DOCK_SIZE): List<String> = when {
        key in dock -> dock
        dock.size >= max -> dock.take(max - 1) + key
        else -> dock + key
    }

    /** The app [add] would push out of the dock, if it is full. */
    fun displacedBy(dock: List<String>, key: String, max: Int = MAX_DOCK_SIZE): String? =
        if (key !in dock && dock.size >= max) dock[max - 1] else null

    fun remove(dock: List<String>, key: String): List<String> = dock - key

    /** Called when a package is fully uninstalled (not when it is replaced by an update). */
    fun forgetPackage(prefs: Preferences, packageName: String): Preferences {
        fun String.belongs() = substringBefore('/') == packageName
        return prefs.copy(
            dock = prefs.dock.filterNot { it.belongs() },
            dockExtra = prefs.dockExtra.filterNot { it.belongs() },
            knownApps = prefs.knownApps.filterNot { it.belongs() }.toSet(),
            hidden = prefs.hidden.filterNot { it.belongs() }.toSet(),
            history = prefs.history.filterNot { it.appKey.belongs() },
        )
    }

    fun recordLaunch(prefs: Preferences, key: String, now: Long): Preferences = prefs.copy(
        history = (listOf(LaunchRecord(key, now)) + prefs.history.filter { it.appKey != key })
            .take(Preferences.MAX_HISTORY),
    )
}
