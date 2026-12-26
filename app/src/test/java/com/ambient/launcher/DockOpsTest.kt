package com.ambient.launcher

import com.ambient.launcher.data.Appearance
import com.ambient.launcher.data.DockOps
import com.ambient.launcher.data.InstalledApp
import com.ambient.launcher.data.Preferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DockOpsTest {
    private fun app(pkg: String, label: String, leanback: Boolean = true, system: Boolean = false) =
        InstalledApp("$pkg/.Main", pkg, label, leanback, system)

    private val netflix = app("com.netflix.ninja", "Netflix")
    private val youtube = app("com.google.android.youtube.tv", "YouTube", system = true)
    private val disney = app("com.disney.disneyplus", "Disney+")
    private val tvSettings = app("com.android.tv.settings", "Settings", system = true)
    private val phoneOnly = app("com.example.phone", "Phone app", leanback = false)

    @Test
    fun seedPutsUserAppsFirstAlphabeticallyAndSkipsUtilities() {
        val dock = DockOps.seed(listOf(youtube, netflix, tvSettings, disney, phoneOnly))
        assertEquals(listOf(disney.key, netflix.key, youtube.key), dock)
    }

    @Test
    fun seedRespectsMaximum() {
        val many = (1..20).map { app("com.example.app$it", "App %02d".format(it)) }
        assertEquals(DockOps.MAX_DOCK_SIZE, DockOps.seed(many).size)
    }

    @Test
    fun resettingTheDockLeavesHiddenAppsOut() {
        val apps = (1..8).map { app("p$it", "App $it") }
        val reset = Preferences(dockSeeded = false, hidden = setOf("p2/.Main"))
        val after = DockOps.reconcile(reset, apps)
        assertEquals(listOf(1, 3, 4, 5, 6, 7).map { "p$it/.Main" }, after.dock)
        assertEquals(setOf("p2/.Main"), after.hidden)
    }

    @Test
    fun uninstalledAppStaysOutOfTheDock() {
        val seeded = DockOps.reconcile(Preferences(), listOf(netflix, disney))
        val forgotten = DockOps.forgetPackage(seeded, netflix.packageName)
        assertSame(forgotten, DockOps.reconcile(forgotten, listOf(disney)))
        assertEquals(listOf(disney.key), forgotten.dock)
    }

    @Test
    fun reconcileSeedsOnceThenAppendsOnlyNewTvApps() {
        val first = DockOps.reconcile(Preferences(), listOf(netflix, youtube))
        assertTrue(first.dockSeeded)
        assertEquals(listOf(netflix.key, youtube.key), first.dock)

        // User removes YouTube; it must not come back on the next reconcile.
        val edited = first.copy(dock = DockOps.remove(first.dock, youtube.key))
        val again = DockOps.reconcile(edited, listOf(netflix, youtube))
        assertSame(edited, again)

        // A newly installed TV app is appended; a phone-only app is not.
        val withNew = DockOps.reconcile(edited, listOf(netflix, youtube, disney, phoneOnly))
        assertEquals(listOf(netflix.key, disney.key), withNew.dock)
        assertTrue(phoneOnly.key in withNew.knownApps)
    }

    @Test
    fun reconcileIgnoresEmptyListsSoUpdatesDoNotWipeTheDock() {
        val seeded = DockOps.reconcile(Preferences(), listOf(netflix))
        assertSame(seeded, DockOps.reconcile(seeded, emptyList()))
    }

    @Test
    fun moveClampsAtEdges() {
        val dock = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), DockOps.move(dock, "a", 1))
        assertEquals(listOf("a", "b", "c"), DockOps.move(dock, "a", -1))
        assertEquals(listOf("c", "a", "b"), DockOps.move(dock, "c", -5))
        assertEquals(dock, DockOps.move(dock, "missing", 1))
    }

    @Test
    fun forgetPackageRemovesEverywhere() {
        val p = Preferences(dock = listOf(netflix.key, disney.key), knownApps = setOf(netflix.key), hidden = setOf(netflix.key))
            .let { DockOps.recordLaunch(it, netflix.key, 1L) }
        val after = DockOps.forgetPackage(p, "com.netflix.ninja")
        assertEquals(listOf(disney.key), after.dock)
        assertFalse(netflix.key in after.knownApps)
        assertFalse(netflix.key in after.hidden)
        assertTrue(after.history.isEmpty())
    }

    @Test
    fun recordLaunchKeepsMostRecentFirstWithoutDuplicates() {
        var p = Preferences()
        p = DockOps.recordLaunch(p, "a", 1)
        p = DockOps.recordLaunch(p, "b", 2)
        p = DockOps.recordLaunch(p, "a", 3)
        assertEquals(listOf("a", "b"), p.history.map { it.appKey })
        repeat(Preferences.MAX_HISTORY + 5) { p = DockOps.recordLaunch(p, "x$it", 10L + it) }
        assertEquals(Preferences.MAX_HISTORY, p.history.size)
    }

    @Test
    fun reconcileTrimsAnOldOversizedDock() {
        val keys = (1..9).map { "p$it/.Main" }
        val prefs = Preferences(dock = keys, dockSeeded = true, knownApps = keys.toSet())
        val installed = (1..9).map { app("p$it", "App $it") }
        assertEquals(keys.take(DockOps.MAX_DOCK_SIZE), DockOps.reconcile(prefs, installed).dock)
    }

    @Test
    fun newAppsJoinTheDockOnlyWhileThereIsRoom() {
        val keys = (1..6).map { "p$it/.Main" }
        val prefs = Preferences(dock = keys, dockSeeded = true, knownApps = keys.toSet())
        val installed = (1..7).map { app("p$it", "App $it") }
        assertEquals(keys, DockOps.reconcile(prefs, installed).dock)
    }

    @Test
    fun addingToAFullDockReplacesTheLastApp() {
        val full = (1..6).map { "k$it" }
        assertEquals("k6", DockOps.displacedBy(full, "new"))
        assertEquals(full.take(5) + "new", DockOps.add(full, "new"))
        assertEquals(null, DockOps.displacedBy(full.take(5), "new"))
        assertEquals(full.take(5) + "new", DockOps.add(full.take(5), "new"))
        assertEquals(full, DockOps.add(full, "k3"))
    }

    private val alternative = Preferences(
        dock = (1..6).map { "k$it" },
        dockSeeded = true,
        appearance = Appearance(alternativeLayout = true),
    )

    private fun Preferences.pin(key: String) = DockOps.updatePinned(this) { DockOps.add(it, key, DockOps.capacity(this)) }

    @Test
    fun alternativeDockHoldsMoreWithoutChangingTheOriginalDock() {
        val pinned = alternative.pin("k7").pin("k8")
        assertEquals((1..8).map { "k$it" }, DockOps.pinned(pinned))
        assertEquals(alternative.dock, pinned.dock)

        val original = pinned.copy(appearance = Appearance(alternativeLayout = false))
        assertEquals(alternative.dock, DockOps.pinned(original))
        assertEquals("k6", DockOps.displacedBy(DockOps.pinned(original), "new", DockOps.capacity(original)))
    }

    @Test
    fun alternativeDockReplacesTheLastAppWhenFull() {
        val full = (7..12).fold(alternative) { p, i -> p.pin("k$i") }
        assertEquals("k12", DockOps.displacedBy(DockOps.pinned(full), "new", DockOps.capacity(full)))
        assertEquals((1..11).map { "k$it" } + "new", DockOps.pinned(full.pin("new")))
    }

    @Test
    fun movingAcrossTheOriginalLimitKeepsEveryApp() {
        val moved = DockOps.updatePinned(alternative.pin("k7")) { DockOps.move(it, "k7", -1) }
        assertEquals(listOf("k1", "k2", "k3", "k4", "k5", "k7", "k6"), DockOps.pinned(moved))
        assertEquals("k7", moved.dock.last())
        assertEquals(listOf("k6"), moved.dockExtra)
    }

    @Test
    fun anAppAddedToBothDocksShowsOnce() {
        val both = alternative.copy(dock = listOf("k1", "k7"), dockExtra = listOf("k7", "k8"))
        assertEquals(listOf("k1", "k7", "k8"), DockOps.pinned(both))
    }

    @Test
    fun hidingAndUninstallingReachTheExtraApps() {
        val p = alternative.copy(dockExtra = listOf(netflix.key, disney.key))
        assertEquals(listOf(disney.key), DockOps.hide(p, netflix.key).dockExtra)
        assertTrue(netflix.key in DockOps.hide(p, netflix.key).hidden)
        assertEquals(listOf(netflix.key), DockOps.forgetPackage(p, disney.packageName).dockExtra)
    }
}
