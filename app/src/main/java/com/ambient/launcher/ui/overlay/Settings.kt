package com.ambient.launcher.ui.overlay

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import com.ambient.launcher.data.FontChoice
import com.ambient.launcher.ui.theme.AmbientMotion
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ambient.launcher.BuildConfig
import com.ambient.launcher.apps.AppEntry
import com.ambient.launcher.data.Appearance
import com.ambient.launcher.data.ClockFormat
import com.ambient.launcher.data.DateStyle
import com.ambient.launcher.data.GlassStyle
import com.ambient.launcher.data.LauncherState
import com.ambient.launcher.data.Rotation
import com.ambient.launcher.data.ScreensaverBackground
import com.ambient.launcher.data.TemperatureUnit
import com.ambient.launcher.data.WallpaperCollection
import com.ambient.launcher.data.WeatherLocation
import com.ambient.launcher.data.resolve
import com.ambient.launcher.media.WatchNextAccess
import com.ambient.launcher.system.SystemShortcuts
import com.ambient.launcher.ui.LocalActions
import com.ambient.launcher.ui.LocalGraph
import com.ambient.launcher.ui.components.Backdrop
import com.ambient.launcher.ui.components.tvClickable
import com.ambient.launcher.ui.home.TimeText
import com.ambient.launcher.ui.theme.AmbientColors
import com.ambient.launcher.ui.theme.AmbientType
import com.ambient.launcher.wallpaper.WallpaperEntry
import kotlinx.coroutines.launch

private enum class Section(val title: String) {
    WALLPAPER("Wallpaper"),
    APPEARANCE("Appearance"),
    CLOCK("Clock & date"),
    WEATHER("Weather"),
    APPS("Apps & dock"),
    WATCHING("Keep watching"),
    PLAYING("Now playing"),
    DEVICE("Device"),
    ABOUT("About"),
}

/** First focusable of the visible section; the nav column's Right key goes here. */
private val LocalSectionEntry = androidx.compose.runtime.staticCompositionLocalOf { FocusRequester() }

@Composable
private fun Modifier.sectionEntry(): Modifier = this.focusRequester(LocalSectionEntry.current)

private fun <T> List<T>.after(current: T): T = this[(indexOf(current) + 1).mod(size)]
private fun onOff(b: Boolean) = if (b) "On" else "Off"

@Composable
fun SettingsScreen(
    state: LauncherState,
    apps: List<AppEntry>,
    backdrop: Backdrop,
    onOpenAllApps: () -> Unit,
    onStartScreensaver: () -> Unit,
    onDismiss: () -> Unit,
) {
    FullScreenOverlay(onDismiss = onDismiss, backdrop = backdrop) {
        var section by remember { mutableStateOf(Section.WALLPAPER) }
        val navFocus = remember { FocusRequester() }
        // One entry point per section, so focus never lands on a page that is animating out.
        val entries = remember { Section.entries.associateWith { FocusRequester() } }
        val density = LocalDensity.current
        InitialFocus(navFocus)
        Row(Modifier.fillMaxSize().padding(start = 42.dp, end = 42.dp, top = 34.dp)) {
            Column(Modifier.width(200.dp).fillMaxHeight()) {
                BasicText("Settings", style = AmbientType.screenTitle, modifier = Modifier.padding(start = 14.dp, bottom = 18.dp))
                Column(Modifier.focusRestorer().focusGroup()) {
                    Section.entries.forEach { s ->
                        ActionRow(
                            s.title,
                            modifier = (if (s == Section.WALLPAPER) Modifier.focusRequester(navFocus) else Modifier)
                                .focusProperties { right = entries.getValue(section) },
                            value = if (s == section) "›" else null,
                            onFocus = { section = s },
                            onClick = { section = s },
                        )
                    }
                }
            }
            Spacer(Modifier.width(28.dp))
            // Moving between sections fades the new page in while it drifts a little in the
            // direction of travel (down the list: content rises; up the list: it settles down).
            AnimatedContent(
                targetState = section,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                transitionSpec = {
                    val forward = targetState.ordinal > initialState.ordinal
                    val shift = with(density) { 24.dp.roundToPx() }
                    val enter = fadeIn(tween(260, delayMillis = 60)) +
                        slideInVertically(tween(340, easing = AmbientMotion.focusEasing)) { if (forward) shift else -shift }
                    val exit = fadeOut(tween(150)) +
                        slideOutVertically(tween(220, easing = AmbientMotion.focusEasing)) { if (forward) -shift / 2 else shift / 2 }
                    (enter togetherWith exit).using(SizeTransform(clip = false))
                },
                label = "settingsSection",
            ) { shown ->
                val scroll = rememberScrollState()
                Column(
                    Modifier
                        .fillMaxSize()
                        .fadingEdges(scroll)
                        .verticalScroll(scroll)
                        .padding(top = 46.dp, bottom = 40.dp)
                        .focusRestorer()
                        .focusGroup(),
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(LocalSectionEntry provides entries.getValue(shown)) {
                        when (shown) {
                            Section.WALLPAPER -> WallpaperSection(state)
                            Section.APPEARANCE -> AppearanceSection(state, onStartScreensaver)
                            Section.CLOCK -> ClockSection(state)
                            Section.WEATHER -> WeatherSection(state)
                            Section.APPS -> AppsSection(state, apps, onOpenAllApps)
                            Section.WATCHING -> WatchingSection(state)
                            Section.PLAYING -> NowPlayingSection(state)
                            Section.DEVICE -> DeviceSection()
                            Section.ABOUT -> AboutSection()
                        }
                    }
                }
            }
        }
    }
}

/**
 * Softly fades scrolled content out at the top and bottom edges, so rows glide in and out of
 * view while scrolling instead of being cut off. Only drawn when there is content past the edge.
 */
private fun Modifier.fadingEdges(scroll: androidx.compose.foundation.ScrollState): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val edge = 36.dp.toPx()
        val h = size.height
        if (h <= 0f) return@drawWithContent
        val top = (scroll.value / edge).coerceIn(0f, 1f) * edge
        val bottom = ((scroll.maxValue - scroll.value) / edge).coerceIn(0f, 1f) * edge
        if (top <= 0f && bottom <= 0f) return@drawWithContent
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent,
                (top / h) to Color.Black,
                ((h - bottom) / h) to Color.Black,
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

@Composable
private fun AppearanceSection(state: LauncherState, onStartScreensaver: () -> Unit) {
    val actions = LocalActions.current
    val a = state.prefs.appearance
    SectionHeader("Layout")
    ActionRow(
        "Alternative Home Layout",
        modifier = Modifier.sectionEntry(),
        value = onOff(a.alternativeLayout),
        subtitle = "Status and quick actions on top, Continue Watching in the middle, a compact dock below",
        onClick = { actions.updateAppearance { it.copy(alternativeLayout = !it.alternativeLayout) } },
    )
    SectionHeader("Text")
    ActionRow(
        "Font",
        value = if (a.font == FontChoice.MONTSERRAT) "Montserrat" else "Default",
        subtitle = "Used for the clock and all text",
        onClick = { actions.updateAppearance { it.copy(font = FontChoice.entries.after(it.font)) } },
    )
    BasicText(
        "The quick brown fox · 4:48 · Dec 14",
        style = AmbientType.cardTitle,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
    )
    SectionHeader("Screensaver")
    val minutes = a.screensaverMinutes
    ActionRow(
        "Start screensaver",
        value = when (minutes) {
            0 -> "Off"
            1 -> "After 1 minute"
            else -> "After $minutes minutes"
        },
        subtitle = "When the home screen is idle, the dock fades away and the clock moves to the centre",
        onClick = {
            actions.updateAppearance {
                it.copy(screensaverMinutes = Appearance.SCREENSAVER_CHOICES.after(it.screensaverMinutes.takeIf { m -> m in Appearance.SCREENSAVER_CHOICES } ?: 5))
            }
        },
    )
    ActionRow(
        "Background",
        value = when (a.screensaverBackground) {
            ScreensaverBackground.WALLPAPER -> "Wallpaper"
            ScreensaverBackground.DIMMED -> "Dimmed wallpaper"
            ScreensaverBackground.BLACK -> "Black"
        },
        subtitle = "Dimmed and Black also soften the clock, to protect the screen",
        onClick = {
            actions.updateAppearance { it.copy(screensaverBackground = ScreensaverBackground.entries.after(it.screensaverBackground)) }
        },
    )
    ActionRow("Preview screensaver", subtitle = "Press any button to come back", onClick = onStartScreensaver)
    SectionHeader("Surfaces")
    ActionRow(
        "Glass surfaces", value = if (a.glass == GlassStyle.BLUR) "Frosted" else "Translucent",
        subtitle = "Translucent is lighter on older TV hardware",
        onClick = { actions.updateAppearance { it.copy(glass = GlassStyle.entries.after(it.glass)) } },
    )
}

@Composable
private fun WallpaperSection(state: LauncherState) {
    val graph = LocalGraph.current
    val actions = LocalActions.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val entries by graph.wallpapers.catalog.entries.collectAsStateWithLifecycle()
    val prefs = state.prefs.wallpaper
    val current = entries.firstOrNull { it.id == prefs.currentId }

    SectionHeader("Wallpaper")
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .focusRestorer()
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val entryId = prefs.currentId?.takeIf { id -> entries.any { it.id == id } } ?: entries.firstOrNull()?.id
        entries.forEach { e ->
            WallpaperThumb(
                e, selected = e.id == prefs.currentId,
                modifier = if (e.id == entryId) Modifier.sectionEntry() else Modifier,
            ) { graph.wallpapers.select(e.id) }
        }
    }
    if (current != null) {
        InfoText(listOf(current.title, current.location).filter { it.isNotBlank() }.joinToString(" — ") +
            if (current.credit.isNotBlank()) "  ·  Photo: ${current.credit} (${current.license})" else "")
    }
    ActionRow(
        "Next wallpaper",
        modifier = if (entries.isEmpty()) Modifier.sectionEntry() else Modifier,
        onClick = { graph.wallpapers.next() },
    )
    val rotationLabels = mapOf(Rotation.OFF to "Off", Rotation.HOURLY to "Every hour", Rotation.EVERY_3_HOURS to "Every 3 hours", Rotation.DAILY to "Daily")
    ActionRow("Change automatically", value = rotationLabels[prefs.rotation], onClick = {
        actions.updateWallpaper { it.copy(rotation = Rotation.entries.after(it.rotation), lastChangedAt = System.currentTimeMillis()) }
    })
    ActionRow(
        "Match time of day", value = onOff(prefs.matchTimeOfDay),
        subtitle = "Dawn, day, dusk and night scenes, using local sunrise and sunset when weather is on",
        onClick = { actions.updateWallpaper { it.copy(matchTimeOfDay = !it.matchTimeOfDay) } },
    )
    ActionRow(
        "Depth effect", value = onOff(prefs.depthEffect),
        subtitle = "The clock sits behind mountains, trees and buildings",
        onClick = { actions.updateWallpaper { it.copy(depthEffect = !it.depthEffect) } },
    )
    val collectionLabels = mapOf(WallpaperCollection.ALL to "All", WallpaperCollection.BUNDLED to "Ambient landscapes", WallpaperCollection.IMPORTED to "My wallpapers")
    ActionRow("Collection", value = collectionLabels[prefs.collection], onClick = {
        actions.updateWallpaper { it.copy(collection = WallpaperCollection.entries.after(it.collection)) }
    })

    SectionHeader("Your own wallpapers")
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val id = graph.wallpapers.catalog.import(uri)
            if (id != null) graph.wallpapers.select(id) else actions.toast("That image couldn't be imported")
        }
    }
    val canPick = remember {
        context.packageManager.resolveActivity(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), PackageManager.MATCH_DEFAULT_ONLY) != null
    }
    if (canPick) ActionRow("Import an image", onClick = { picker.launch("image/*") })
    ActionRow("Rescan imported wallpapers", onClick = { graph.wallpapers.catalog.rescan() })
    InfoText(
        "Copy landscape photos (JPEG, PNG or WebP) to this TV with scripts/push-wallpaper.ps1, or:\n" +
            "adb push photo.jpg ${graph.wallpapers.catalog.importDir?.path ?: "/sdcard/Android/data/com.ambient.launcher/files/wallpapers"}/\n" +
            "Ambient finds the skyline automatically for the depth effect when it can.",
    )
}

@Composable
private fun WallpaperThumb(entry: WallpaperEntry, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val graph = LocalGraph.current
    val px = with(LocalDensity.current) { 120.dp.roundToPx() }
    val image: ImageBitmap? by produceState<ImageBitmap?>(null, entry.id) { value = graph.wallpapers.thumbnail(entry, px) }
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .size(120.dp, 67.5.dp)
            .drawWithContent {
                drawContent()
                val gap = 3.dp.toPx()
                if (focused || selected) {
                    drawRoundRect(
                        color = if (focused) AmbientColors.ring else Color(0x88FFFFFF),
                        topLeft = androidx.compose.ui.geometry.Offset(-gap, -gap),
                        size = androidx.compose.ui.geometry.Size(size.width + 2 * gap, size.height + 2 * gap),
                        cornerRadius = CornerRadius(13.dp.toPx()),
                        style = Stroke(if (focused) 2.dp.toPx() else 1.dp.toPx()),
                    )
                }
            }
            .clip(shape)
            .background(Color(0x22FFFFFF))
            .onFocusChanged { focused = it.isFocused }
            .tvClickable(onClick = onClick),
    ) {
        image?.let { Image(it, entry.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
private fun ClockSection(state: LauncherState) {
    val actions = LocalActions.current
    val context = LocalContext.current
    val a = state.prefs.appearance
    val system24 = TimeText.system24h(context)
    val now = System.currentTimeMillis()
    SectionHeader("Clock")
    val formatLabel = when (a.clockFormat) {
        ClockFormat.SYSTEM -> "Device setting (${if (system24) "24-hour" else "12-hour"})"
        ClockFormat.H12 -> "12-hour"
        ClockFormat.H24 -> "24-hour"
    }
    ActionRow("Time format", modifier = Modifier.sectionEntry(), value = formatLabel, onClick = { actions.updateAppearance { it.copy(clockFormat = ClockFormat.entries.after(it.clockFormat)) } })
    SectionHeader("Date")
    ActionRow("Date style", value = TimeText.date(now, a.dateStyle), onClick = { actions.updateAppearance { it.copy(dateStyle = DateStyle.entries.after(it.dateStyle)) } })
    InfoText("Time zone and network time are managed by Android: Device > Date & time.")
}

@Composable
private fun WeatherSection(state: LauncherState) {
    val graph = LocalGraph.current
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    val a = state.prefs.appearance
    var results by remember { mutableStateOf<List<WeatherLocation>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    SectionHeader("Weather")
    ActionRow("Show weather", modifier = Modifier.sectionEntry(), value = onOff(a.showWeather), onClick = { actions.updateAppearance { it.copy(showWeather = !it.showWeather) } })
    val unit = a.temperatureUnit
    val unitLabel = when (unit) {
        TemperatureUnit.AUTO -> "Automatic (${if (unit.resolve() == TemperatureUnit.FAHRENHEIT) "°F" else "°C"})"
        TemperatureUnit.CELSIUS -> "Celsius"
        TemperatureUnit.FAHRENHEIT -> "Fahrenheit"
    }
    ActionRow("Units", value = unitLabel, onClick = { actions.updateAppearance { it.copy(temperatureUnit = TemperatureUnit.entries.after(it.temperatureUnit)) } })

    SectionHeader("Location")
    val loc = state.location
    InfoText(
        when {
            loc == null -> "No location set — weather is hidden."
            loc.fromTimeZone -> "${loc.name}${if (loc.detail.isNotBlank()) ", ${loc.detail}" else ""} (from the device time zone)"
            else -> "${loc.name}${if (loc.detail.isNotBlank()) ", ${loc.detail}" else ""}"
        },
    )
    TextInputRow(
        label = "Search city",
        imeAction = ImeAction.Search,
        onSubmit = { q ->
            searching = true
            error = null
            scope.launch {
                results = runCatching { graph.weather.search(q) }.onFailure { error = "Search needs an internet connection." }.getOrNull()
                searching = false
            }
        },
    )
    if (searching) InfoText("Searching…")
    error?.let { InfoText(it) }
    results?.let { list ->
        if (list.isEmpty()) InfoText("No places found.")
        list.forEach { r ->
            ActionRow(r.name, subtitle = r.detail.ifBlank { null }, onClick = {
                actions.setLocation(r)
                results = null
            })
        }
    }
    ActionRow("Use the device time zone", onClick = { actions.useTimeZoneLocation() })
    if (loc != null) ActionRow("Remove location", onClick = { actions.setLocation(null) })
    InfoText("Weather comes from Open-Meteo (open-meteo.com) without an account. Only the chosen coordinates are sent, at most every 30 minutes while the home screen is visible.")
}

@Composable
private fun AppsSection(state: LauncherState, apps: List<AppEntry>, onOpenAllApps: () -> Unit) {
    val actions = LocalActions.current
    val p = state.prefs
    SectionHeader("Dock")
    ActionRow("Show app names", modifier = Modifier.sectionEntry(), value = onOff(p.appearance.showAppNames), onClick = { actions.updateAppearance { it.copy(showAppNames = !it.showAppNames) } })
    ActionRow("Add or arrange apps", subtitle = "Hold select on any app for Move, Add to dock, Remove or Hide", onClick = onOpenAllApps)
    ActionRow("Reset dock", subtitle = "Rebuild the dock from installed TV apps", onClick = { actions.resetDock() })
    SectionHeader("Hidden apps")
    val hidden = apps.filter { it.key in p.hidden }
    if (hidden.isEmpty()) InfoText("No hidden apps. Hiding removes an app from Ambient without uninstalling it.")
    hidden.forEach { app -> ActionRow(app.label, value = "Unhide", onClick = { actions.unhide(app.key) }) }
    SectionHeader("History")
    ActionRow("Clear recently opened", value = "${p.history.size}", onClick = { actions.clearHistory() })
}

@Composable
private fun WatchingSection(state: LauncherState) {
    val graph = LocalGraph.current
    val actions = LocalActions.current
    val access by graph.watchNext.access.collectAsStateWithLifecycle()
    val items by graph.watchNext.items.collectAsStateWithLifecycle()
    val a = state.prefs.appearance
    SectionHeader("Keep watching")
    ActionRow("Show on home screen", modifier = Modifier.sectionEntry(), value = onOff(a.showKeepWatching), onClick = { actions.updateAppearance { it.copy(showKeepWatching = !it.showKeepWatching) } })
    when (access) {
        WatchNextAccess.GRANTED -> ActionRow("Access to Watch Next", value = "Allowed", subtitle = "${items.size} item(s) currently shared by apps")
        WatchNextAccess.NOT_GRANTED -> ActionRow("Allow access to Watch Next", value = "Not allowed", onClick = { actions.requestWatchNextPermission() })
        WatchNextAccess.UNSUPPORTED -> ActionRow("Watch Next", value = "Not available", enabled = false)
    }
    InfoText(
        "Keep watching shows only what apps publish to Android TV's Watch Next list. Many streaming apps " +
            "publish only to Google's own home screen; their history isn't readable by other launchers. " +
            "When nothing is shared, the row stays hidden.",
    )
}

@Composable
private fun NowPlayingSection(state: LauncherState) {
    val graph = LocalGraph.current
    val actions = LocalActions.current
    val allowed by graph.nowPlaying.access.collectAsStateWithLifecycle()
    val a = state.prefs.appearance
    SectionHeader("Now playing")
    ActionRow("Show Spotify", modifier = Modifier.sectionEntry(), value = onOff(a.showNowPlaying), onClick = { actions.updateAppearance { it.copy(showNowPlaying = !it.showNowPlaying) } })
    ActionRow(
        "Notification access",
        value = if (allowed) "Allowed" else "Not allowed",
        subtitle = if (allowed) "Turn off under Notification access > Ambient Now playing"
        else "Allow Ambient Now playing (or run scripts/enable-now-playing.ps1)",
        onClick = { actions.startIntent(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
    )
    InfoText(
        "Shows the current Spotify track on the home screen and screensaver. Android only shares it with " +
            "apps that have notification access; Ambient does not read your notifications or other apps' playback.",
    )
}

@Composable
private fun DeviceSection() {
    val context = LocalContext.current
    val actions = LocalActions.current
    val shortcuts = remember { SystemShortcuts.settings(context) }
    val inputs = remember { SystemShortcuts.inputs(context) }
    val isDefault = remember { SystemShortcuts.isDefaultHome(context) }
    val home = remember { SystemShortcuts.currentHomePackage(context) }
    SectionHeader("Home app")
    if (isDefault) {
        ActionRow("Ambient is the home app", modifier = Modifier.sectionEntry(), value = "✓")
    } else {
        ActionRow("Make Ambient the home app", modifier = Modifier.sectionEntry(), value = home?.substringAfterLast('.')?.let { "Now: $it" }, onClick = {
            if (!actions.requestHomeRole()) actions.toast("This TV doesn't offer a home-app choice. See the README for the ADB method.")
        })
    }
    InfoText(
        "On Google TV the built-in launcher keeps the Home button even when another home app is chosen. " +
            "Ambient can always be opened from the app list.",
    )
    if (com.ambient.launcher.system.HomeButtonService.isNeeded(context)) {
        val serviceOn = remember { com.ambient.launcher.system.HomeButtonService.isEnabled(context) }
        ActionRow(
            "Home button opens Ambient",
            value = if (serviceOn) "On" else "Off",
            subtitle = if (serviceOn) "Turn off in Accessibility > Ambient Home button"
            else "Turn on in Accessibility > Ambient Home button (or scripts/enable-home-button.ps1)",
            onClick = {
                shortcuts.firstOrNull { it.id == "accessibility" }?.let { actions.startIntent(it.intent) }
                    ?: actions.toast("Open Settings > Accessibility on the TV")
            },
        )
    }
    SectionHeader("Android settings")
    shortcuts.forEach { s -> ActionRow(s.title, onClick = { actions.startIntent(s.intent) }) }
    SectionHeader("Inputs")
    if (inputs.isEmpty()) InfoText("This device has no HDMI or tuner inputs.")
    inputs.forEach { s -> ActionRow(s.title, onClick = { actions.startIntent(s.intent) }) }
}

@Composable
private fun AboutSection() {
    val graph = LocalGraph.current
    val entries by graph.wallpapers.catalog.entries.collectAsStateWithLifecycle()
    SectionHeader("Ambient")
    ActionRow("Version", modifier = Modifier.sectionEntry(), value = BuildConfig.VERSION_NAME)
    InfoText("No ads, no analytics, no accounts, no tracking. Everything runs on this TV; the only network request is the optional weather lookup.")
    SectionHeader("Wallpaper credits")
    entries.filter { it.bundled }.forEach { e ->
        ActionRow(e.title, subtitle = "${e.credit} · ${e.license} · Wikimedia Commons")
    }
    SectionHeader("Fonts")
    InfoText("Roboto Flex, © The Roboto Flex Project Authors, SIL Open Font License 1.1.")
    InfoText("Montserrat, © The Montserrat Project Authors, SIL Open Font License 1.1.")
}

/** Single-line text input that opens the TV keyboard on select. */
@Composable
private fun TextInputRow(label: String, imeAction: ImeAction, onSubmit: (String) -> Unit) {
    val state = rememberTextFieldState()
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
        BasicText(label, style = AmbientType.rowValue, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
        BasicTextField(
            state = state,
            lineLimits = TextFieldLineLimits.SingleLine,
            inputTransformation = InputTransformation.maxLengthTrim(60),
            textStyle = AmbientType.rowTitle,
            cursorBrush = SolidColor(Color.White),
            keyboardOptions = KeyboardOptions(imeAction = imeAction),
            onKeyboardAction = {
                onSubmit(state.text.toString())
                keyboard?.hide()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .background(Color(0x1FFFFFFF), RoundedCornerShape(10.dp))
                .border(if (focused) 2.dp else 1.dp, if (focused) AmbientColors.ring else Color(0x26FFFFFF), RoundedCornerShape(10.dp))
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { e ->
                    val code = e.nativeKeyEvent.keyCode
                    if (e.type == KeyEventType.KeyUp && (code == android.view.KeyEvent.KEYCODE_DPAD_CENTER || code == android.view.KeyEvent.KEYCODE_ENTER)) {
                        keyboard?.show()
                        true
                    } else {
                        false
                    }
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}
