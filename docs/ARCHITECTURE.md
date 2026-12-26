# Architecture

Ambient is a single-module, single-activity Kotlin app using Jetpack Compose (foundation only — no
Material or TV Material components), Coroutines/Flow and DataStore. There is no backend, no
dependency-injection framework and no background service (apart from the opt-in accessibility
service, which only reacts to the Home key).

```
app/src/main/java/com/ambient/launcher/
├── AmbientApplication.kt, MainActivity.kt   process + the single HOME/LEANBACK activity
├── core/        AppGraph (manual DI, process scope), Http (HttpURLConnection GET)
├── data/        Models (Preferences, LauncherState), StateJson, LauncherStore (DataStore), DockOps (pure)
├── apps/        AppRepository (discovery, launch, package broadcasts), IconTiles (tile rendering + cache)
├── wallpaper/   WallpaperCatalog, WallpaperLoader, WallpaperController, WallpaperPicker (pure),
│                ImageMath (blur, skyline DP), SkylineMaskGenerator (automatic depth masks)
├── weather/     WeatherRepository (Open-Meteo + cache), Weather (WMO codes)
├── media/       WatchNextRepository (TvContract.WatchNextPrograms)
├── system/      SystemShortcuts (settings intents, HDMI inputs, home role), HomeButtonService
└── ui/          HomeRoot, LauncherActions, theme/, components/ (Glass, TvClick, Icons),
                 home/ (DepthClock, WallpaperLayer, Dock, Tiles, TopBar, KeepWatching, AlternativeHome, Time),
                 overlay/ (Settings, AllApps, AppMenu, Overlay)
```

## Data flow

- **One persisted document.** `LauncherStore` keeps `LauncherState` (preferences + weather location)
  in a DataStore file written as JSON by `StateJson`. Every mutation is a pure
  `(LauncherState) -> LauncherState` transform, so writes are atomic and ordered. Unknown fields and
  enum values fall back to defaults; older multi-profile files migrate to the active profile.
- **Repositories expose `StateFlow`s** (`apps`, `weather`, `watchNext.items`, `wallpapers.current`).
  The UI collects them with `collectAsStateWithLifecycle`, so collection stops when the home screen
  is not visible.
- **`LauncherActions`** turns UI intents into store updates and activity starts.
- **Pure logic is isolated and unit-tested:** `DockOps` (seeding, reconciling installs, moves,
  history), `WallpaperPicker` (rotation, collections, time of day), `StateJson`, `ImageMath`,
  `SkylineMaskGenerator.computeFromPixels`, `WeatherCodes`, `TimeText.clock`.

## Rendering strategy

The target GPU (Mali-G31 MP2) is fill-rate bound at 1080p, so the per-frame work is kept to roughly
one full-screen opaque bitmap plus small surfaces:

| Layer | How it is drawn | Per-frame cost |
|---|---|---|
| Wallpaper | One hardware bitmap decoded at exactly the window size; scrims are **baked into the bitmap** at load time | 1 opaque full-screen draw |
| Depth clock | Digits drawn into an offscreen layer (only the clock's box), then the precomputed foreground mask is subtracted with `DstOut`. The layer is cached and re-rendered only when the minute changes. | 1 cached texture |
| Glass (dock, cards, panels) | A rounded rect filled with a `BitmapShader` of a **pre-blurred 1/8-scale copy** of the wallpaper, mapped to window coordinates, plus a tint and hairline. No `RenderEffect`, no clip masks. | 2 rounded-rect fills |
| Tiles | App artwork rendered once per app version into square bitmaps with baked rounded corners, cached in memory and on disk | small bitmap draws |
| Focus | Scale + ring animated from the focus callback, read only in `graphicsLayer`/draw | no recomposition |

Wallpaper changes crossfade by animating a single float read in the draw phase of the wallpaper,
clock and glass nodes, so transitions never recompose the UI.

### Depth effect

`tools/wallpapers/prepare_wallpapers.py` crops each bundled photo to 16:9, then finds the skyline
with dynamic programming over a cost image that combines a colour-gradient term and a region term
(sky-likeness above, ground-likeness below, from k-means colour models sampled outside a per-image
band). The path is refined at full resolution, anti-aliased and feathered, and stored as an
alpha-only PNG. At runtime the PNG is decoded once into an `ALPHA_8` bitmap.

For user photos the same algorithm runs on device (`SkylineMaskGenerator`, 320 px working width,
a few tens of milliseconds) the first time the photo is shown; the result is cached as a small text
file of skyline heights and rendered as an anti-aliased path at screen size. A confidence check
rejects photos without a clear sky/ground split. Plugging in a segmentation model later only means
producing a mask bitmap in `WallpaperLoader.maskFor` — the renderer takes any alpha mask.

### Layout

All dimensions are written against a fixed **960 × 540 dp canvas** measured from the reference
screenshots (clock cap height 159 dp at 87 dp from the top, dock 77 dp tall with 56 dp tiles, …).
`AmbientCanvas` overrides `LocalDensity` so that canvas always maps to the real window, keeping the
proportions identical at 720p, 1080p and 4K.

`Appearance.alternativeLayout` switches the home screen to `AlternativeHome`: a top row, a details and
poster row, and a floating dock in a column that adapts to the window's height. The wallpaper, apps
grid, screensaver, menus and data sources are shared with the original layout. The first six pinned
apps are `Preferences.dock`, shared by both layouts; the rest are in `dockExtra`, which the original
layout ignores. Both rows scroll in whole-tile steps from the focus callback instead of Compose's
scroll-to-focus, which mixes the focused tile's scaled position with its unscaled size.

## Focus and input

- `tvClickable` handles select on key-up, long-press via key repeat or the Menu key, and ignores a
  key-up whose key-down was delivered elsewhere (so the press that opens a menu never activates an
  item in it).
- Each row is a `focusGroup` with `focusRestorer`, so returning to a row restores its last item.
- Settings sections change with a short fade + vertical drift in the direction of travel
  (`AnimatedContent`), each section with its own focus entry point and scroll state; scrolled
  content fades out softly at the top and bottom edges.
- Settings, All apps and the app menu are full-screen dialog windows: the home screen keeps its own
  focus state and gets it back automatically when they close.
- `onNewIntent` with `CATEGORY_HOME` (a Home press while Ambient is in front) closes overlays and
  focuses the first app. Back on the home screen is consumed.

## Screensaver

`HomeRoot` tracks the last key press seen by the home window. After the configured idle time (only
while the activity is resumed and nothing is open on top) it animates a single `HomeMotion.progress`
value from 0 to 1: the dock and Keep watching fade and sink, the date line and the clock translate
to the centre, and a per-minute drift (a few dp) protects against burn-in. The clock moves its
digits inside its offscreen layer rather than moving the layer, so the depth mask stays aligned
with the wallpaper; the mask fades out as the clock centres. All of this is read in layer/draw
phases only. The first key after idling is consumed (down, repeats and up). While the screensaver
can run, the window keeps the screen on (so Google TV's own screensaver does not cover it), for at
most 4 hours of continuous screensaver, after which the system's screensaver/sleep take over.

## Lifecycle and background work

- The clock updates from `ACTION_TIME_TICK` (plus time/zone changes), registered only while the
  activity is started. Nothing polls.
- Weather refreshes while the home screen is visible, at most every 30 minutes (cached on disk,
  shown for up to 3 hours when offline).
- Package changes arrive through a dynamically registered receiver; updates (`EXTRA_REPLACING`)
  never remove dock entries, and only `PACKAGE_FULLY_REMOVED` forgets an app.
- Startup: the app list and icon tiles are read from disk caches immediately, PackageManager is
  queried in the background, the wallpaper decodes off the main thread and the home fades in when it
  is ready. Weather and Watch Next never block startup.

## Decisions

| Decision | Why |
|---|---|
| Compose foundation, no TV Material | The design is fully custom; Material components would be restyled anyway and add size. Plain `focusable`/key handling covers TV input. |
| Manual DI (`AppGraph`) | A handful of process-wide singletons; a framework would add startup cost and indirection for no benefit. |
| DataStore + hand-written JSON | One small document, atomic updates, no serialization plugin or reflection. |
| `HttpURLConnection` + `org.json` | Two tiny GET requests; no networking or JSON libraries needed. |
| Cached blur instead of `RenderEffect` | Real-time blur measured as a large share of the GPU budget on the target; the backdrop never moves, so a pre-blurred copy is visually equivalent. |
| Static subsetted font instances (≈40 KB each) | Roboto Flex (default) and Montserrat (option), both OFL. `AmbientType` reads its styles from snapshot state, so switching fonts recomposes all text without a restart; the clock picks its face from the same setting and shrinks to fit wide faces. |
| Release build signed with the debug key | Sideload-only project; R8 + non-debuggable is required for representative performance. |
| No multi-profile support | Requested to be single-user; older state files migrate automatically. |
| Opt-in accessibility service for the Home key | The only non-destructive way to put a third-party launcher on the Home button on Google TV (see PLATFORM-LIMITATIONS.md). |
