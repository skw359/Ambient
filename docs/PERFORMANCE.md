# Performance

All numbers were measured on the target device — Chromecast with Google TV 4K (Amlogic S905D3,
4 × Cortex-A55, Mali-G31, 2 GB RAM, 32-bit userspace, 1920 × 1080 @ 59.94 Hz, Android 12) — with
the **release** build, using `scripts\measure-performance.ps1` (December 2026).

## Results

| Metric | Ambient | Stock Google TV launcher | Target |
|---|---|---|---|
| Cold start to first frame (`am start -W`, process killed, n=5) | **366–410 ms**, median 390 ms | — ¹ | < 1 s |
| Hot start (back from another app, n=5) | **91–99 ms**, median 97 ms | — | near-instant |
| Dock navigation: frames missing their deadline ² | **6.5 %** | 2.4 % | 0 % |
| Dock navigation: frame time p50 / p90 / p99 ² | **22 / 34 / 38 ms** | 32 / 44 / 73 ms | — |
| GPU time per frame p50 / p99 ² | 15 / 19 ms ³ | 17 / — ms | ≤ 16.7 ms |
| Memory (total PSS, idle on home) | **83–85 MB** | 139 MB (+58 MB `coreservices` process) | low |
| CPU while idle on home (60 s) | **0.06–0.11 CPU-s/min (≈0.1–0.2 % of one core)** | — | minimal |
| APK size (release) | 4.7 MB, of which 3.0 MB wallpapers | — | — |

¹ The stock launcher was not force-stopped for a cold-start comparison (avoids disrupting the
system home). ² 150 arrow-key events, 120 ms apart, injected by `monkey` (arrow keys only), after a
60-event warm-up; same seed for both launchers. "Frame time" is gfxinfo's intended-vsync-to-complete
duration (latency), "deadline" is gfxinfo's new jank metric. ³ GPU frequency scaling keeps GPU time
close to the frame budget under light load; GPU time was 8 ms median under heavier input.

The first launch after an install is slower (≈1–2 s) because ART has not compiled anything yet.
`scripts\install.ps1` performs the same profile-guided compilation Android does in the background,
which gives the numbers above immediately.

## What changed, and why (evidence-driven)

| Change | Measured effect |
|---|---|
| Scrim gradients baked into the wallpaper bitmap instead of drawn each frame | GPU p50 20 ms → 8 ms (with the next change) |
| Glass drawn as a `BitmapShader`-filled rounded rect instead of `clipPath` + image | (as above; removes a coverage mask per surface per frame) |
| Tile focus animations driven from the focus callback, read only in layer/draw | Deadline misses during navigation 10.6 % → 6 % (no recomposition per focus move) |
| Dock caption isolated in its own state-reading composable; no `AnimatedContent` | Fewer UI-thread spikes on focus moves |
| Blurred text shadows removed (scrims provide contrast) | Lower RenderThread issue time |

Earlier design choices that were kept because they measured well: cached 1/8-scale blur, hardware
wallpaper bitmap decoded at window size, disk caches for the app list and icon tiles, the clock in a
cached offscreen layer, `ACTION_TIME_TICK` instead of a timer.

## Remaining gaps

- During continuous navigation about 6 % of frames still miss their deadline, mostly from the UI
  thread starting late (input dispatch) rather than slow drawing. Single, normally paced presses
  animate smoothly. A Macrobenchmark `FrameTimingMetric` run would give cleaner input timing than
  shell-injected keys; Baseline Profile *generation* needs Android 13+ or root, which this device
  does not have, so Ambient relies on the profiles shipped by AndroidX libraries.
- The stock launcher misses fewer deadlines but has noticeably higher frame latency (p99 73 ms vs
  38 ms); both are limited by this device's GPU.

## Reproducing

```powershell
.\scripts\install.ps1 -Build
.\scripts\measure-performance.ps1 -Runs 5
```

For traces: the release build is `profileable`, so Perfetto/Android Studio's profiler work on it:

```powershell
adb shell perfetto -o /data/misc/perfetto-traces/ambient.pftrace -t 10s sched freq gfx view am wm
adb pull /data/misc/perfetto-traces/ambient.pftrace
```
