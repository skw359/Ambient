package com.ambient.launcher.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.currentStateAsState
import com.ambient.launcher.ui.home.HomeMotion
import com.ambient.launcher.ui.home.ScreensaverLayout
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.ambient.launcher.apps.AppEntry
import com.ambient.launcher.data.Appearance
import com.ambient.launcher.data.LauncherState
import com.ambient.launcher.data.WeatherLocation
import com.ambient.launcher.data.resolve
import com.ambient.launcher.ui.components.Backdrop
import com.ambient.launcher.ui.home.ClockLayout
import com.ambient.launcher.ui.home.DateWeatherLine
import com.ambient.launcher.ui.home.DepthClock
import com.ambient.launcher.data.DockOps
import com.ambient.launcher.ui.home.AppsGrid
import com.ambient.launcher.ui.home.LiftTimeline
import com.ambient.launcher.ui.home.Dock
import com.ambient.launcher.ui.home.DockFocus
import com.ambient.launcher.ui.home.SCALE_ROOM
import com.ambient.launcher.ui.home.DockLayout
import com.ambient.launcher.ui.home.KeepWatchingRow
import com.ambient.launcher.ui.home.NowPlayingLayout
import com.ambient.launcher.ui.home.PreloadWideArtwork
import com.ambient.launcher.ui.home.NowPlayingInline
import com.ambient.launcher.ui.home.Separator
import com.ambient.launcher.ui.home.NowPlayingLine
import com.ambient.launcher.media.NowPlayingRepository
import androidx.compose.runtime.produceState
import androidx.compose.ui.focus.focusRequester
import com.ambient.launcher.system.SystemShortcut
import com.ambient.launcher.system.SystemShortcuts
import com.ambient.launcher.ui.components.GearIcon
import com.ambient.launcher.ui.components.InputIcon
import com.ambient.launcher.ui.components.MoonIcon
import com.ambient.launcher.ui.components.WallpaperIcon
import com.ambient.launcher.ui.home.AlternativeHome
import com.ambient.launcher.ui.home.QuickAction
import com.ambient.launcher.ui.overlay.OptionMenu
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.ambient.launcher.ui.home.TimeText
import com.ambient.launcher.ui.home.WallpaperLayer
import com.ambient.launcher.ui.home.rememberMinuteClock
import com.ambient.launcher.ui.home.windowRect
import com.ambient.launcher.ui.overlay.AppMenu
import com.ambient.launcher.ui.overlay.MenuOption
import com.ambient.launcher.ui.overlay.SettingsScreen
import com.ambient.launcher.ui.theme.AmbientMotion
import com.ambient.launcher.ui.theme.AmbientType
import com.ambient.launcher.weather.WeatherSnapshot
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private const val ANDROID_TV_SETTINGS = "com.android.tv.settings"

/** Closing the apps grid: one quick motion back to the home screen. */
private const val LOWER_MS = 320

/** How much larger the dock and date start when coming back from an app (they scale down to 1). */
private const val RETURN_SCALE = 0.1f

private enum class Overlay { NONE, SETTINGS, INPUTS }
private enum class MenuSource { DOCK, DRAWER }

@Composable
fun HomeRoot() {
    val graph = LocalGraph.current
    val stateOrNull by graph.store.state.collectAsStateWithLifecycle()
    val wallpaper by graph.wallpapers.current.collectAsStateWithLifecycle()
    val backdrop = remember { Backdrop() }
    val reveal = remember { Animatable(0f) }

    // Wallpaper changes crossfade in the draw phase; the first one fades the whole home in.
    LaunchedEffect(wallpaper) {
        val next = wallpaper ?: return@LaunchedEffect
        val shown = backdrop.current
        if (shown == null) {
            backdrop.current = next
            reveal.animateTo(1f, tween(420))
        } else if (shown !== next) {
            backdrop.previous = shown
            backdrop.current = next
            backdrop.progress = 0f
            animate(0f, 1f, animationSpec = tween(AmbientMotion.WALLPAPER_MS)) { v, _ -> backdrop.progress = v }
            backdrop.previous = null
        }
    }

    // Weather refreshes only while the home screen is visible (cached for 30 minutes).
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                graph.weather.refresh()
                delay(10 * 60_000L)
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { if (reveal.value < 1f) drawRect(Color.Black) }
            .graphicsLayer { alpha = reveal.value },
    ) {
        val state = stateOrNull ?: return@Box
        Home(state, backdrop)
    }
}

@Composable
private fun Home(state: LauncherState, backdrop: Backdrop) {
    val graph = LocalGraph.current
    val actions = LocalActions.current
    val context = LocalContext.current
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    val weather by graph.weather.weather.collectAsStateWithLifecycle()
    val watchItems by graph.watchNext.items.collectAsStateWithLifecycle()
    val playingNow by graph.nowPlaying.current.collectAsStateWithLifecycle()
    val prefs = state.prefs
    val appearance = prefs.appearance
    val nowPlaying = playingNow.takeIf { appearance.showNowPlaying }
    val allApps = apps.orEmpty()
    val appsByKey = remember(allApps) { allApps.associateBy { it.key } }
    val appsByPackage = remember(allApps) { allApps.associateBy { it.packageName } }
    val alternative = appearance.alternativeLayout
    val pinned = DockOps.pinned(prefs)
    val dockApps = remember(pinned, alternative, prefs.hidden, appsByKey) {
        pinned.take(DockOps.capacity(prefs)).mapNotNull { appsByKey[it] }.filter { it.key !in prefs.hidden }
    }

    SideEffect {
        backdrop.style = appearance.glass
        AmbientType.use(appearance.font)
    }

    var overlay by remember { mutableStateOf(Overlay.NONE) }
    var menu by remember { mutableStateOf<Pair<AppEntry, MenuSource>?>(null) }
    var movingKey by remember { mutableStateOf<String?>(null) }
    val firstFocus = remember { FocusRequester() }
    val dockFocus = remember(alternative) { DockFocus() }
    val gridFocus = remember { FocusRequester() }

    // ---- Apps grid -----------------------------------------------------------------------------
    // Down on the dock lifts it to the top of the screen, where it becomes the first row of a grid
    // with every other app laid out below it, row after row; the clock and Keep Watching fade away
    // meanwhile. One animated value (lift: linear time 0 resting .. 1 lifted) drives all of it in
    // the layout/draw phases; LiftTimeline turns it into each part's eased progress.
    var appsOpen by remember { mutableStateOf(false) }
    var gridStartColumn by remember { mutableIntStateOf(0) }
    val lift = remember { Animatable(0f) }
    val showGrid by remember { derivedStateOf { appsOpen || lift.value > 0f } }
    val gridApps = remember(allApps, dockApps, prefs.hidden, alternative) {
        val inDock = if (alternative) emptySet() else dockApps.mapTo(HashSet()) { it.key }
        // Android TV's own Settings app is left out: the dock's Settings tile covers it
        // (Settings › Android settings), and a second gear tile would be confusing.
        allApps.filter { it.key !in inDock && it.key !in prefs.hidden && it.packageName != ANDROID_TV_SETTINGS }
    }
    PreloadWideArtwork(gridApps)
    val timeline = remember(gridApps.size) {
        LiftTimeline((gridApps.size + DockLayout.COLUMNS - 1) / DockLayout.COLUMNS)
    }
    // Opening and closing move differently: opening is staggered (dock, then title, then each row
    // in turn; lift is linear time and LiftTimeline eases each part), closing is one quick motion
    // with everything together (lift itself is eased and drives every part directly).
    var lowering by remember { mutableStateOf(false) }
    LaunchedEffect(appsOpen) {
        if (appsOpen) {
            lowering = false
            val ms = (timeline.totalMs * (1f - lift.value)).roundToInt()
            lift.animateTo(1f, tween(ms, easing = LinearEasing))
        } else {
            lowering = true
            lift.animateTo(0f, tween(LOWER_MS, easing = AmbientMotion.focusEasing))
        }
    }
    /** The dock row's own (eased) lift progress. */
    fun dockLift() = if (lowering) lift.value else timeline.dock(lift.value)
    /** Title and grid rows while closing: they fade and sink together, a little ahead of the dock. */
    fun loweringProgress() = ((lift.value - 0.3f) / 0.7f).coerceIn(0f, 1f)
    fun openApps(column: Int) {
        gridStartColumn = column.coerceIn(0, DockLayout.COLUMNS - 1)
        appsOpen = true
    }
    fun closeApps() {
        if (!appsOpen) return
        appsOpen = false
        dockFocus.restore() // out of the grid now, so focus isn't lost when it goes away
    }
    /** Fades the clock, date and Keep Watching out over the first part of the lift. */
    fun homeFade() = 1f - (dockLift() * 1.6f).coerceAtMost(1f)

    val now = rememberMinuteClock()
    // Collected, not read here: reading it would recompose the whole home screen every minute.
    LaunchedEffect(now) { snapshotFlow { now.value }.collect { graph.wallpapers.tick(it) } }

    // Initial focus on the first dock app. The dock can briefly hold only Settings/All apps while
    // the app list loads, so focus is placed again once the first app appears.
    val firstDockKey = dockApps.firstOrNull()?.key
    var initialFocusDone by remember { mutableStateOf(false) }
    LaunchedEffect(firstDockKey != null) {
        if (initialFocusDone) return@LaunchedEffect
        awaitFrame()
        runCatching { firstFocus.requestFocus() }
        if (firstDockKey != null) initialFocusDone = true
    }
    // ---- Screensaver -------------------------------------------------------------------------
    // After the configured idle time on the home screen (nothing open on top), the dock fades away
    // and the clock + date line glide to the centre. Any key wakes it; that first key only wakes.
    val motion = remember { HomeMotion() }
    var idle by remember { mutableStateOf(false) }
    // Time of the last key press. A plain holder, not state: it changes on every key event, and state
    // read by the timer below would recompose the whole home screen each time.
    val lastInput = remember { longArrayOf(SystemClock.elapsedRealtime()) }
    var swallowKey by remember { mutableIntStateOf(-1) }
    var awakeCapReached by remember { mutableStateOf(false) }
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val resumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val timeoutMin = appearance.screensaverMinutes
    val canIdle = timeoutMin > 0 && resumed && overlay == Overlay.NONE && menu == null && movingKey == null

    fun wake() {
        lastInput[0] = SystemClock.elapsedRealtime()
        idle = false
        awakeCapReached = false
    }

    // Leaving the home screen (an app opens) always ends the screensaver; returning starts the timer
    // over (so this must come before the timer).
    LaunchedEffect(resumed) {
        if (!resumed) {
            idle = false
            motion.progress = 0f
        } else {
            lastInput[0] = SystemClock.elapsedRealtime()
        }
    }
    LaunchedEffect(canIdle, timeoutMin, idle) {
        if (!canIdle || idle) return@LaunchedEffect
        // Keys pressed while waiting push the deadline back, so wait again for what is left.
        while (true) {
            val wait = timeoutMin * 60_000L - (SystemClock.elapsedRealtime() - lastInput[0])
            if (wait <= 0) break
            delay(wait)
        }
        idle = true
    }
    // The screensaver starts from the resting home screen.
    LaunchedEffect(idle) { if (idle) closeApps() }
    // Into the screensaver slowly and calmly; back out quickly so the home screen is usable at once.
    LaunchedEffect(idle) {
        animate(
            motion.progress, if (idle) 1f else 0f,
            animationSpec = tween(if (idle) 1600 else 650, easing = FastOutSlowInEasing),
        ) { v, _ -> motion.progress = v }
    }
    // Optional dimmed or black background: the scenery dims slowly once the screensaver is up; waking
    // restores it fast.
    val screensaverDim = appearance.screensaverBackground.dim
    LaunchedEffect(idle, screensaverDim) {
        val target = if (idle) screensaverDim else 0f
        if (target > 0f) delay(900) // let the clock settle in the centre first
        animate(
            motion.dim, target,
            animationSpec = tween(if (target > 0f) ScreensaverLayout.DIM_FADE_MS else 450, easing = FastOutSlowInEasing),
        ) { v, _ -> motion.dim = v }
    }
    // Burn-in protection: drift a few dp to a new spot every minute while the screensaver shows.
    LaunchedEffect(idle, now) {
        if (!idle) return@LaunchedEffect
        snapshotFlow { now.value }.collectLatest { time ->
            val (tx, ty) = ScreensaverLayout.drift(time / 60_000L)
            val sx = motion.driftX
            val sy = motion.driftY
            animate(0f, 1f, animationSpec = tween(6000, easing = FastOutSlowInEasing)) { t, _ ->
                motion.driftX = sx + (tx - sx) * t
                motion.driftY = sy + (ty - sy) * t
            }
        }
    }
    // Ambient's screensaver replaces the system one while it can run, for at most a few hours, after
    // which the TV's own screensaver / sleep settings take over again.
    LaunchedEffect(idle) {
        if (idle) {
            delay(ScreensaverLayout.MAX_AWAKE_MS)
            awakeCapReached = true
        }
    }
    val view = LocalView.current
    val keepAwake = canIdle && !awakeCapReached
    DisposableEffect(view, keepAwake) {
        view.keepScreenOn = keepAwake
        onDispose { view.keepScreenOn = false }
    }

    // Home pressed while already home: close everything and return to the first dock tile.
    LaunchedEffect(Unit) {
        graph.homePresses.collect {
            wake()
            overlay = Overlay.NONE
            menu = null
            movingKey = null
            appsOpen = false
            runCatching { firstFocus.requestFocus() }
            lift.snapTo(0f)
        }
    }

    // A short fade of the interface when coming back from an app (the wallpaper stays put).
    val chrome = remember { Animatable(1f) }
    // Centre (window px) of the tile the last app was opened from; the return scales down onto it.
    val launchCenter = remember { floatArrayOf(-1f, -1f) }
    fun noteLaunch(r: android.graphics.Rect?) {
        if (r == null || r.isEmpty) { launchCenter[0] = -1f; return }
        launchCenter[0] = r.exactCenterX()
        launchCenter[1] = r.exactCenterY()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var pausedAt by remember { mutableStateOf(0L) }
    var resumeTick by remember { mutableStateOf(0) }
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> pausedAt = System.currentTimeMillis()
                Lifecycle.Event.ON_START -> if (pausedAt > 0 && System.currentTimeMillis() - pausedAt > 1500) resumeTick++
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(resumeTick) {
        if (resumeTick > 0) {
            chrome.snapTo(0f)
            chrome.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        }
    }

    BackHandler(enabled = movingKey != null) { movingKey = null }
    // Back on the home screen itself does nothing (there is nowhere to go back to).
    BackHandler(enabled = movingKey == null) { }
    BackHandler(enabled = appsOpen && movingKey == null) { closeApps() }

    // If the focused tile disappears (e.g. an app moved into or out of the dock from its menu),
    // put focus back on the dock.
    val homeHasFocus = remember { BooleanArray(1) }
    // The same applies to the Now playing card, which goes away when Spotify stops.
    LaunchedEffect(menu == null, overlay == Overlay.NONE, nowPlaying == null, watchItems, alternative) {
        if (menu != null || overlay != Overlay.NONE) return@LaunchedEffect
        awaitFrame()
        awaitFrame()
        if (homeHasFocus[0]) return@LaunchedEffect
        if (alternative && appsOpen) runCatching { gridFocus.requestFocus() } else dockFocus.restore()
    }
    val inputs by produceState(emptyList<SystemShortcut>(), alternative) {
        if (alternative) value = withContext(Dispatchers.IO) { SystemShortcuts.inputs(context) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .onFocusChanged { homeHasFocus[0] = it.hasFocus }
            .onPreviewKeyEvent { e ->
                val code = e.nativeKeyEvent.keyCode
                lastInput[0] = SystemClock.elapsedRealtime()
                when {
                    // Finish swallowing the key that woke the screen (its repeats and key-up).
                    code == swallowKey -> {
                        if (e.type == KeyEventType.KeyUp) swallowKey = -1
                        true
                    }
                    idle && e.type == KeyEventType.KeyDown -> {
                        wake()
                        swallowKey = code
                        true
                    }
                    else -> false
                }
            },
    ) {
        // Nothing of the wallpaper shows under the open apps grid's blurred copy or the fully black
        // screensaver, so it isn't drawn there: a full-screen fill saved on every frame.
        val wallpaperCovered = remember {
            derivedStateOf {
                motion.dim >= 1f || (lift.value >= 1f && backdrop.current?.backdrop?.hasAlpha == false)
            }
        }
        WallpaperLayer(backdrop, covered = { wallpaperCovered.value }, modifier = Modifier.fillMaxSize())
        // Black veil for the dimmed and black screensaver backgrounds; drawn only while dimming.
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                val d = motion.dim
                if (d > 0f) drawRect(Color.Black, alpha = d)
            },
        )
        // Behind the apps grid the wallpaper softens: its blurred copy and a scrim fade in.
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                val o = dockLift()
                if (o <= 0f) return@drawBehind
                backdrop.current?.backdrop?.let {
                    drawImage(
                        it,
                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                        alpha = o,
                        filterQuality = FilterQuality.Low,
                    )
                }
                drawRect(Color(0xFF080810), alpha = 0.4f * o)
            },
        )

        val system24 = TimeText.system24h(context)
        val clockText = remember(appearance.clockFormat, system24) {
            derivedStateOf { TimeText.clock(now.value, appearance.clockFormat, system24) }
        }
        DepthClock(
            time = clockText,
            backdrop = backdrop,
            depthEnabled = prefs.wallpaper.depthEffect,
            font = appearance.font,
            motion = motion,
            modifier = Modifier
                .offset(ClockLayout.BOX_LEFT.dp, ClockLayout.BOX_TOP.dp)
                .size(ClockLayout.BOX_WIDTH.dp, ClockLayout.BOX_HEIGHT.dp)
                .graphicsLayer { alpha = if (alternative) motion.progress else homeFade() },
        )

        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val c = chrome.value
                alpha = c
                // Settles down from slightly enlarged, centred on the tile the app was opened from.
                val k = 1f + RETURN_SCALE * (1f - c)
                scaleX = k
                scaleY = k
                transformOrigin = if (launchCenter[0] < 0f) TransformOrigin.Center
                else TransformOrigin(launchCenter[0] / size.width, launchCenter[1] / size.height)
            },
        ) {
            // In the screensaver, a line under the centred clock while music is playing.
            if (nowPlaying?.playing == true) {
                NowPlayingLine(
                    item = nowPlaying,
                    app = appsByPackage[NowPlayingRepository.SPOTIFY],
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = ScreensaverLayout.PLAYING_TOP.dp)
                        .graphicsLayer {
                            alpha = motion.progress * motion.textAlpha
                            translationX = motion.driftX.dp.toPx()
                            translationY = motion.driftY.dp.toPx()
                        },
                )
            }

            if (alternative) {
                DateLine(
                    now = now,
                    appearance = appearance,
                    location = state.location,
                    weather = weather,
                    weatherVisible = true,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = NowPlayingLayout.top)
                        .height(NowPlayingLayout.height)
                        .graphicsLayer {
                            alpha = motion.progress * motion.textAlpha
                            translationX = motion.driftX.dp.toPx()
                            translationY = motion.progress * (ScreensaverLayout.CENTER_SHIFT + motion.driftY).dp.toPx()
                        },
                )
                AlternativeHome(
                    dockApps = dockApps,
                    watchItems = if (appearance.showKeepWatching) watchItems else emptyList(),
                    appsByPackage = appsByPackage,
                    quickActions = buildList {
                        if (inputs.isNotEmpty()) {
                            add(QuickAction("Inputs", { InputIcon(it) }) {
                                inputs.singleOrNull()?.let { actions.startIntent(it.intent) } ?: run { overlay = Overlay.INPUTS }
                            })
                        }
                        add(QuickAction("Next wallpaper", { WallpaperIcon(it) }) { graph.wallpapers.next() })
                        add(QuickAction("Screensaver", { MoonIcon(it) }) { idle = true })
                        add(QuickAction("Settings", { GearIcon(it) }) { overlay = Overlay.SETTINGS })
                    },
                    backdrop = backdrop,
                    firstFocus = firstFocus,
                    dockFocus = dockFocus,
                    movingKey = movingKey,
                    showLabels = appearance.showAppNames,
                    focusable = { !appsOpen },
                    visibility = { (1f - motion.progress) * homeFade() },
                    dockSink = { maxOf(motion.progress, dockLift()) },
                    onMove = actions::moveInDock,
                    onMoveDone = { movingKey = null },
                    onLaunch = { app, coords ->
                        val r = coords?.windowRect()
                        noteLaunch(r)
                        actions.launch(app, r)
                    },
                    onMenu = { menu = it to MenuSource.DOCK },
                    onAllApps = { openApps(0) },
                    onOpen = { item -> noteLaunch(null); actions.resume(item) },
                    status = {
                        StatusLine(clockText, now, appearance, state.location, weather)
                    },
                    nowPlaying = nowPlaying?.let { playing ->
                        {
                            NowPlayingInline(
                                item = playing,
                                app = appsByPackage[NowPlayingRepository.SPOTIFY],
                                onOpen = { noteLaunch(null); actions.openNowPlaying() },
                                onPlayPause = { graph.nowPlaying.playPause() },
                                textMaxWidth = 200.dp,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                // Keep Watching sits above the dock; a wrapped (taller) dock pushes it up, and if it
                // would run into the clock it is left out.
                val dockTop = 540.dp - 1.dp - DockLayout.captionHeight - DockLayout.panelHeight(dockApps.size)
                // Anchored by its bottom edge (cards end at 417 dp with a one-row dock); the row with its
                // heading is about 100 dp tall and must stay below the clock (which ends at 246 dp).
                val watchBottom = minOf(417.dp, dockTop - 16.dp)
                // One centred line: the date and weather, or the date and the song while Spotify has
                // something. In the screensaver the song moves under the clock, so here it fades out, the
                // weather comes back and the line shifts by half the song's width to stay centred.
                var songWidth by remember { mutableIntStateOf(0) }
                val showWatching = appearance.showKeepWatching && watchItems.isNotEmpty() && watchBottom - 100.dp >= 256.dp
                Row(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = NowPlayingLayout.top)
                        .height(NowPlayingLayout.height)
                        .graphicsLayer {
                            val p = motion.progress
                            val song = if (nowPlaying != null) songWidth else 0
                            alpha = motion.textAlpha * homeFade()
                            translationX = p * (motion.driftX.dp.toPx() + song / 2f)
                            translationY = p * (ScreensaverLayout.CENTER_SHIFT + motion.driftY).dp.toPx()
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DateLine(now = now, appearance = appearance, location = state.location, weather = weather, weatherVisible = nowPlaying == null || idle, modifier = Modifier)
                    if (nowPlaying != null) {
                        Row(
                            Modifier
                                .onSizeChanged { songWidth = it.width }
                                .graphicsLayer { alpha = 1f - motion.progress },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Separator()
                            // Down goes back to the dock tile focus came from (or on to Keep Watching).
                            NowPlayingInline(
                                item = nowPlaying,
                                app = appsByPackage[NowPlayingRepository.SPOTIFY],
                                onOpen = { noteLaunch(null); actions.openNowPlaying() },
                                onPlayPause = { graph.nowPlaying.playPause() },
                                modifier = Modifier
                                    .onPreviewKeyEvent { e ->
                                        val down = e.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN
                                        if (!down || showWatching || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        dockFocus.restore()
                                        true
                                    },
                            )
                        }
                    }
                }

                if (showWatching) {
                    KeepWatchingRow(
                        items = watchItems,
                        appsByPackage = appsByPackage,
                        backdrop = backdrop,
                        onOpen = { item -> noteLaunch(null); actions.resume(item) },
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 42.dp, bottom = 540.dp - watchBottom)
                            .graphicsLayer {
                                alpha = (1f - motion.progress) * homeFade()
                                translationY = motion.progress * ScreensaverLayout.DOCK_SINK.dp.toPx()
                            },
                    )
                }

                Dock(
                    apps = dockApps,
                    backdrop = backdrop,
                    firstFocus = firstFocus,
                    movingKey = movingKey,
                    onMove = actions::moveInDock,
                    onMoveDone = { movingKey = null },
                    onLaunch = { app, coords ->
                        val r = coords?.windowRect()
                        noteLaunch(r)
                        actions.launch(app, r)
                    },
                    onMenu = { menu = it to MenuSource.DOCK },
                    onSettings = { overlay = Overlay.SETTINGS },
                    onAllApps = { openApps(dockFocus.lastIndex) },
                    onCollapse = { closeApps() },
                    expanded = appsOpen,
                    lift = { dockLift() },
                    focus = dockFocus,
                    showLabels = appearance.showAppNames,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = DockLayout.bottomMargin)
                        // Lifting moves the dock's real position (not just its picture), so focus
                        // search between it and the grid below works on what is on screen.
                        .offset {
                            val l = dockLift()
                            IntOffset(
                                (DockLayout.liftX(dockApps.size).toPx() * l).roundToInt(),
                                (DockLayout.liftY(dockApps.size).toPx() * l).roundToInt(),
                            )
                        }
                        .graphicsLayer {
                            alpha = 1f - motion.progress
                            translationY = motion.progress * ScreensaverLayout.DOCK_SINK.dp.toPx()
                        },
                )
            }

            if (showGrid) {
                // Title in line with the grid's left edge; it fades in with the rows.
                BasicText(
                    "All Apps",
                    style = AmbientType.screenTitle,
                    modifier = Modifier
                        .padding(start = DockLayout.gridLeft, top = DockLayout.titleTop)
                        .graphicsLayer {
                            if (lowering) {
                                alpha = loweringProgress()
                                translationY = (1f - lift.value) * 24.dp.toPx()
                            } else {
                                val p = timeline.title(lift.value)
                                alpha = p
                                translationY = (1f - p) * 24.dp.toPx()
                            }
                        },
                )
                AppsGrid(
                    apps = gridApps,
                    startColumn = gridStartColumn,
                    showLabels = appearance.showAppNames,
                    rowMotion = { r ->
                        if (lowering) {
                            alpha = loweringProgress()
                            translationY = (1f - lift.value) * 48.dp.toPx()
                        } else {
                            // Each row slides up into place (and fades in) on its own beat.
                            val p = timeline.row(lift.value, r)
                            alpha = (p * 1.5f).coerceAtMost(1f)
                            translationY = (1f - p) * 64.dp.toPx()
                        }
                    },
                    onLaunch = { app, coords ->
                        val r = coords?.windowRect()
                        noteLaunch(r)
                        actions.launch(app, r)
                    },
                    onMenu = { menu = it to MenuSource.DRAWER },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = DockLayout.gridLeft,
                            top = (if (alternative) DockLayout.liftedRowTop else DockLayout.gridTop) - SCALE_ROOM,
                        )
                        .focusRequester(gridFocus),
                    onUp = if (alternative) ({ closeApps() }) else null,
                )
            }
        }

    }

    when (overlay) {
        Overlay.SETTINGS -> SettingsScreen(
            state = state,
            apps = allApps,
            backdrop = backdrop,
            onOpenAllApps = {
                overlay = Overlay.NONE
                openApps(0)
            },
            onStartScreensaver = {
                overlay = Overlay.NONE
                idle = true
            },
            onDismiss = { overlay = Overlay.NONE },
        )
        Overlay.INPUTS -> OptionMenu(
            title = "Inputs",
            options = inputs.map { MenuOption(it.title) { actions.startIntent(it.intent) } },
            backdrop = backdrop,
            onDismiss = { overlay = Overlay.NONE },
        )
        Overlay.NONE -> Unit
    }

    menu?.let { (app, source) ->
        val inDock = app.key in pinned
        val options = buildList {
            if (source == MenuSource.DOCK) add(MenuOption("Move") { movingKey = app.key })
            if (inDock) add(MenuOption("Remove from dock") { actions.removeFromDock(app.key) })
            else {
                // A full dock swaps the new app in for its last one; say which, so it's no surprise.
                val displaced = DockOps.displacedBy(pinned, app.key, DockOps.capacity(prefs))?.let { appsByKey[it]?.label }
                val title = if (displaced != null) "Add to dock (replaces $displaced)" else "Add to dock"
                add(MenuOption(title) { actions.addToDock(app.key) })
            }
            add(MenuOption("Hide app") { actions.hide(app.key) })
            add(MenuOption("App info") { actions.appInfo(app) })
        }
        AppMenu(app, options, backdrop, onDismiss = { menu = null })
    }
}

@Composable
private fun DateLine(
    now: State<Long>,
    appearance: Appearance,
    location: WeatherLocation?,
    weather: WeatherSnapshot?,
    weatherVisible: Boolean,
    modifier: Modifier,
) {
    val showWeather = appearance.showWeather && weather != null && location != null
    DateWeatherLine(
        date = TimeText.date(now.value, appearance.dateStyle),
        weather = if (showWeather) weather else null,
        temperature = if (showWeather) weather?.temperature(appearance.temperatureUnit.resolve()) else null,
        modifier = modifier,
        weatherVisible = weatherVisible,
    )
}

@Composable
private fun StatusLine(
    clock: State<String>,
    now: State<Long>,
    appearance: Appearance,
    location: WeatherLocation?,
    weather: WeatherSnapshot?,
) {
    val showWeather = appearance.showWeather && weather != null && location != null
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicText(clock.value, style = AmbientType.dateEmphasis)
        Separator()
        DateWeatherLine(
            date = TimeText.dateWithWeekday(now.value, appearance.dateStyle),
            weather = if (showWeather) weather else null,
            temperature = if (showWeather) weather?.temperature(appearance.temperatureUnit.resolve()) else null,
        )
    }
}
