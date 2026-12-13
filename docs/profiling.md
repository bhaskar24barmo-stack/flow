# WhisperFlow AI — 3D & Overlay Performance Profiling Guide

This guide explains how to measure memory, CPU, frame pacing, and battery impact of the floating assistant (`OverlayService`) comparing **3D Filament (`GLB`)** mode against **2D Canvas (`CharacterView`)** fallback mode on a physical Android phone.

---

## 1. Built-In Power & Performance Modes

WhisperFlow AI reduces overlay overhead automatically:
- **Active (`Listening` / `Thinking` / `Speaking` / `Walking`):** targets smooth animation (~60 fps cap).
- **Idle:** throttles Filament frame rendering to ~24 fps to reduce GPU/CPU wakeups while keeping subtle breathing alive.
- **Sleeping (~90s idle) or Screen Off (`ACTION_SCREEN_OFF`):** pauses the Choreographer render loop completely (`0 fps`) until user touch or `ACTION_SCREEN_ON`.
- **Automatic 2D Fallback:** if OpenGL ES 3.0+ context creation or `.glb` loading fails on low-end GPUs, `CharacterView` falls back automatically to the lightweight Compose Canvas 2D renderer.

---

## 2. Measuring Memory (PSS & Graphics)

Connect your phone with USB debugging enabled and summon the floating character:

```bash
# 1. Measure baseline in 2D mode (Settings > 3D Character = OFF)
adb shell dumpsys meminfo com.whisperflow.ai

# 2. Switch Settings > 3D Character = ON, wait 10 seconds, then re-measure
adb shell dumpsys meminfo com.whisperflow.ai
```

Compare these rows in the output:
- `TOTAL PSS` (target: keep 3D overhead modest, typically +15–35 MB for Filament native + GLB buffers).
- `GL mtrack` / `EGL mtrack` / `Graphics`: verify graphics memory stabilizes rather than growing after switching states or rotating the screen (no swapchain/asset leak).
- Dismiss the assistant (`Stop & Turn Off`) and re-run `dumpsys meminfo com.whisperflow.ai` after forcing GC in Android Studio Profiler to confirm GL buffers are released cleanly.

---

## 3. Measuring CPU Usage

```bash
# Watch process CPU while Idle, Roaming, Listening, and Sleeping
adb shell top -n 10 -d 2 | findstr whisperflow
# Or via dumpsys:
adb shell dumpsys cpuinfo | findstr whisperflow
```

Expected behavior:
- **Idle (3D throttled):** low single-digit % CPU on mid-range SoCs.
- **Sleeping / Screen Off:** ~`0.0%` CPU for rendering.
- **Listening / Speaking:** brief spike during speech recognition & jaw/clip blending, returning to idle immediately on release.

---

## 4. Measuring Battery & GPU Frame Pacing

1. **Reset battery stats before a 15-minute idle + dictation test:**
   ```bash
   adb shell dumpsys batterystats --reset
   ```
2. Leave the overlay active for 15 minutes (including ~10 minutes in Sleeping/Screen-off states and ~10 dictations), then inspect:
   ```bash
   adb shell dumpsys batterystats com.whisperflow.ai
   ```
   Check `Estimated power use`, `Foreground service` time, and `Wake lock` counts (WhisperFlow holds no partial wake locks while idle).
3. **Android Studio Profiler:**
   - Attach **CPU / Energy / Memory Profiler** to `com.whisperflow.ai`.
   - Toggle **3D Character** ON vs OFF and drag/roam the overlay to confirm UI frames stay within budget with zero dropped frames (`Choreographer` warnings).
