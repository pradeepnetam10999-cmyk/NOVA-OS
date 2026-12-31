# NOVA OS Architecture Documentation

NOVA OS is a lightweight, high-performance Android Home Launcher built with Kotlin and Jetpack Compose, structured around a strictly separated **9-module + `:app` architecture** designed to evolve from an ordinary Android APK into a custom AOSP-based operating system.

---

## 1. Module Dependency Graph

```
:launcher-core               (pure domain models, CapabilityTier, LauncherPreferences, NovaFormat)
  ├── :virtual-memory-manager  (ActivityManager, Debug.MemoryInfo, DEFLATE swap store, KernelZramBridge)
  ├── :virtual-gpu-manager     (EGL/GLES20 probe, Vulkan feature detection, Choreographer frame pacing)
  ├── :virtual-storage-manager (StatFs stats, cache trim, .nvd CRC32 sparse virtual disk containers)
  ├── :cpu-resource-manager    (CPU topology, process CPU% delta, thermal status, JobScheduler awareness)
  ├── :app-manager             (LauncherApps observer, LruCache icons, SAF -> FileProvider APK installer)
  └── :performance-monitor     (lifecycle-aware aggregator, rolling sparklines, benchmark suite, report)
        └── :settings-module   (9 dedicated settings pages + lightweight NovaIcons + glass design system)
              └── :launcher-ui (Home Screen, Telemetry Hub pager, App Drawer, Quick Actions, gestures)
                    └── :app   (AndroidManifest HOME filter, FileProvider, NovaApplication, MainActivity)
```

All hardware-management modules (`virtual-memory-manager`, `virtual-gpu-manager`, `virtual-storage-manager`, `cpu-resource-manager`), `app-manager`, and `performance-monitor` contain **zero Compose / UI dependencies**, enabling reuse inside privileged Android system services or native AOSP daemons later.

---

## 2. Three-Tier Capability Separation (Hardware Honesty Model)

Every feature in NOVA OS is explicitly classified and surfaced in the UI under one of three tiers:

| Tier | Scope | Examples in NOVA OS |
|---|---|---|
| **Tier A — Standard Android APK** | Works inside the standard Android app sandbox without root or system signature. | Home Launcher (`CATEGORY_HOME`), app discovery/launching, `LruCache` icons, APK import/SHA-256 verification + `PackageInstaller`, physical RAM/heap/PSS monitoring, DEFLATE storage-backed swap pool (capped safely by disk up to 20 GB target), `onTrimMemory` eviction, EGL/GLES/Vulkan capability probe, live `Choreographer` frame pacing, `StatFs` storage telemetry, `.nvd` sparse virtual disks, process CPU%/thermal status, cold startup timing. |
| **Tier B — Privileged System Permission** | Requires system app placement, signature permissions, or user-granted special access. | Optional `PACKAGE_USAGE_STATS` (implemented when user enables Usage Access), cross-process memory accounting (`DUMP`), cross-app storage quotas/cache clearing (`CLEAR_APP_CACHE`), system `SurfaceFlinger`/`gfxinfo` telemetry, silent package installation (`INSTALL_PACKAGES`), system-wide `/proc/stat` CPU profiling, full notification shade replacement. |
| **Tier C — Custom AOSP / Linux Kernel** | Requires AOSP framework changes, `init`/SEPolicy rules, vendor HALs, or Linux kernel modifications. | Kernel `zram` / swapfile management and `lmkd` tuning (`KernelZramBridge` stub ready), custom GPU scheduler/Vulkan WSI/DRM driver changes, loopback/FUSE/ext4 mounting of `.nvd` virtual disks via `vold`, custom CPU EAS/cpuset governors, isolated Android app execution containers (`AppExecutionEnvironment` contract ready). |

---

## 3. Virtual Hardware Subsystems

### Virtual RAM Manager (`:virtual-memory-manager`)
- **Physical RAM vs. Storage Swap Separation:** `MemorySnapshot` reports physical device RAM (`ActivityManager.MemoryInfo`), JVM heap, process PSS/native heap (`Debug.MemoryInfo`), and kernel `/proc/meminfo` swap (when readable) **separately** from the app-space swap pool. Storage-backed swap is never presented as physical RAM.
- **Swap Store (`VirtualSwapStore`):** Manages `.nswap` segments under `filesDir/nova_vmem_swap/` with optional `Deflater.BEST_SPEED` / `Inflater` compression, bounded by `min(userTargetGb, safeAvailableStorage)`. Uses LRU eviction on cap pressure and responds to `ComponentCallbacks2.onTrimMemory`.
- **AOSP Extension Point:** `KernelZramBridge` defines the interface for future `zram`/swapfile kernel integration.

### Virtual GPU Manager (`:virtual-gpu-manager`)
- **Capability Probe:** Reads OpenGL ES version (`deviceConfigurationInfo`), Vulkan hardware version & level (`PackageManager.systemAvailableFeatures`), display resolution/HDR/refresh modes, and queries `GL_VENDOR`, `GL_RENDERER`, and `GL_VERSION` via a short-lived 1×1 offscreen EGL pbuffer context that is immediately destroyed (zero leaked GPU memory).
- **Frame Pacing Monitor:** Hooks `Choreographer.FrameCallback` only while the launcher is in the foreground, emitting ~4 Hz snapshots of effective FPS, average/p50/p95/p99 frame durations, and jank counts.
- **Refresh Rate Hints:** Maps `RenderProfile` (`POWER_SAVER`, `BALANCED`, `HIGH_REFRESH`) to `WindowManager.LayoutParams.preferredDisplayModeId` on Android 11+.

### Virtual Storage Manager (`:virtual-storage-manager`)
- **Storage Telemetry:** Uses `StatFs` for internal storage and walks app-owned directories to break down APK, cache, data, swap pool, and `.nvd` container sizes.
- **Sparse Virtual Disk Format (`.nvd`):** Writes a 36-byte header (`"NOVAVDSK"` magic + format version + logical MB + block KB + timestamp + CRC32 checksum) and reserves sparse capacity on disk under `filesDir/nova_vdisk/`, ready for future AOSP loopback/FUSE mounting.

### CPU Resource Manager (`:cpu-resource-manager`)
- Reads SoC model, core count, ABIs, optional per-core `cpufreq` values (gracefully falling back when SELinux restricts `/sys`), `PowerManager.getCurrentThermalStatus()`, `isPowerSaveMode`, and pending `JobScheduler` count.
- Estimates process CPU% via `Process.getElapsedCpuTime()` deltas over `SystemClock.elapsedRealtime()`. **Zero persistent background polling services.**

---

## 4. Zero-Bloat Engineering Decisions

To keep startup fast and APK size minimal, NOVA OS intentionally avoids:
- Reflection-heavy DI frameworks (uses lightweight manual `NovaContainer`)
- Large icon packs like `material-icons-extended` (uses ~10 KB custom vector `NovaIcons`)
- Image loading libraries like Glide/Coil (uses a bounded 6 MB `LruCache<String, Bitmap>`)
- Compose Navigation library (uses zero-overhead `AnimatedContent` sealed state routing)
- Persistent background services (all telemetry stops inside `MainActivity.onStop()`)
- Database/ORM dependencies (uses async `SharedPreferences` + `StateFlow` in `LauncherPreferences`)
