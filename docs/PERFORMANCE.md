# Performance

All numbers were measured on the target device — Chromecast with Google TV 4K (Amlogic S905D3,
4 × Cortex-A55, Mali-G31, 2 GB RAM, 32-bit userspace, 1920 × 1080 @ 59.94 Hz, Android 12 at the time) — with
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

### 1.1.1

The results table above predates these changes. They were compared with 1.1.0 on the same device,
now on Android 14 (UTTA.260813.002), on 16 December 2026. Don't compare these numbers with the
table above: the firmware and the number of runs differ.

| Metric | 1.1.0 | 1.1.1 | |
|---|---|---|---|
| Opening Ambient after a force-stop, median of 10 (two rounds each ¹ ³) | 388 / 374 ms | **345 / 350 ms** | about 9 % faster |
| Graphics memory ¹ | 73.2 / 67.1 MB | **62.8 / 61.9 MB** | 5–10 MB less |
| Native heap ¹ | 35.6 / 34.7 MB | **32.0 / 32.0 MB** | about 3 MB less |
| Opening All Apps: slow UI-thread frames per opening ² | 2.7 | **1.4** | about half |
| Opening All Apps: late frames ² | 26 of 306 (8.5 %) | 28 of 380 (7.4 %) | no clear change |
| Opening All Apps: median p90 / p99 frame time ² | 46 / 61 ms | 44 / 57 ms | no clear change |
| Hot start, median of 10 ¹ | 91 / 95 ms | 90 / 92 ms | no change |
| Dock navigation: late frames ¹ | 1.96 / 2.38 % | 2.00 / 2.10 % | no change |
| Idle CPU over 60 s ¹ | 1.26 / 1.12 s | 1.08 / 1.01 s | small, only two rounds |
| Total PSS ¹ | 146.7 / 129.0 MB | 132.8 / 141.6 MB | too noisy to compare |

¹ `measure-performance.ps1`, alternating the two builds (old, new, old, new). ² First opening after a
force-stop, 9 valid runs of 1.1.0 and 11 of 1.1.1. These were not alternated: 1.1.0 was
measured at night and 1.1.1 the next morning, so treat small differences as noise.
³ Not a true cold start, although these results first called it one: with Now Playing turned on,
Android restarts Ambient's process for its notification listener about 0.1 s after a force-stop, so
the process was already running and only the home screen was created.

What was changed, and what each change is meant to do (only the total was measured, not each one):

| Change | Intended effect |
|---|---|
| Idle-timer input time and the minute clock no longer read in `Home`'s composition | No full home recomposition on every key press and every minute |
| Wallpaper skipped while the open apps grid or the black screensaver covers it | One full-screen fill less per frame there |
| App tiles kept as hardware bitmaps; grid artwork preloaded 2 s after the home screen appears | No tile decoding or texture uploads while the grid opens; no second copy in the heap |
| Wallpaper, blurred backdrop and depth mask decoded in parallel | Shorter black screen when Ambient opens |
| App labels cached per version; no duplicate app query or catalog parse at startup | Less work at startup and when returning from an app |
| Imported photos that need cropping stay marked opaque | No blending for the full-screen wallpaper |
| Hand-written baseline profile for Ambient's own code | Less interpreted code on the first runs after an install |

### 1.1.2

Based on Perfetto traces of Ambient opening after a force-stop (process already running, see ³).
Each version was launched 10 times per round, with tracing on, alternating the versions. "Fade-in
starts" is when the wallpaper is ready and the black screen begins to clear. Medians:

| Version | Rounds | First frame | Fade-in starts |
|---|---|---|---|
| 1.1.1 | 1 / 2 / 3 / 4 | 387 / 384 / 386 / 379 ms | 518 / 516 / 519 / 517 ms |
| Wallpaper decodes one at a time, as in 1.1.0 | 1 / 2 | 393 / 398 ms | 527 / 524 ms |
| Two decodes at a time instead of three | 1 / 2 | 372 / 373 ms | 510 / 506 ms |
| Baseline profile covers Kotlin, coroutines and AndroidX too | 1 / 2 / 3 / 4 | 366 / 367 / 364 / 365 ms | 480 / 487 / 480 / 486 ms |
| **Both changes (1.1.2)** | 3 / 4 | **365 / 358 ms** | **476 / 471 ms** |

Cost of both changes: total PSS went from 94.5 / 94.1 MB to 96.5 / 97.5 MB, mostly compiled code.
Opening All Apps has the same 2 late frames of 35; its slowest frame was 53-57 ms instead of
46-53 ms (12 openings each).

## Remaining gaps

- While Ambient opens, the main thread is still blocked for about 20 ms (uninterruptible sleep, ended
  by a wallpaper decoding thread), probably by contention for the process's memory map. It happens
  with one, two or three decodes at a time.
- During continuous navigation some frames still miss their deadline (about 6 % when first measured
  on Android 12, about 2 % in the longer Android 14 runs), mostly from the UI thread starting late
  (input dispatch) rather than slow drawing. Single, normally paced presses animate smoothly. A
  Macrobenchmark `FrameTimingMetric` run would give cleaner input timing than
  shell-injected keys. `baseline-prof.txt` is written by hand: it lists all of Ambient's own code, plus
  Kotlin, coroutines and AndroidX. Generating a profile needs Android 13+ or root,
  so it may be possible now that the device runs Android 14; this hasn't been tried.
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
