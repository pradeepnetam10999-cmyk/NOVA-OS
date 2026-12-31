# NOVA OS

Lightweight, futuristic Android Home Launcher written in Kotlin & Jetpack Compose with a modular **Virtual Hardware Management Architecture** designed to evolve into a custom AOSP-based OS.

## Highlights
- **Real Android Home Launcher** (`CATEGORY_HOME`, `CATEGORY_DEFAULT`, `ROLE_HOME` switcher)
- **Ultra-lightweight R8 Release APK: 1.2 MB** (single `classes.dex`, zero Hilt/Glide/Coil/Room/icon-pack bloat, Baseline Profile included)
- **9 Modular Subprojects + `:app`**:
  - `:launcher-core` — domain models, capability tiers, preferences (`StateFlow`), formatters
  - `:launcher-ui` — Home Screen, Telemetry Hub pager, App Drawer, Quick Actions, gestures
  - `:app-manager` — live `LauncherApps` observer, bounded `LruCache` icons, categories, APK import/SHA-256 inspector + `FileProvider` → Android Package Installer
  - `:virtual-memory-manager` — real RAM/heap/PSS telemetry, `onTrimMemory` pressure controller, DEFLATE storage-backed swap pool (1–20 GB configurable cap, strictly separate from physical RAM), `KernelZramBridge` contract
  - `:virtual-gpu-manager` — real OpenGL ES/Vulkan capability probe (offscreen EGL10 pbuffer), display refresh rate modes, live `Choreographer` frame pacing & jank monitor
  - `:virtual-storage-manager` — `StatFs` telemetry, cache cleanup, I/O benchmark, CRC32-verified `.nvd` sparse virtual disk container format
  - `:cpu-resource-manager` — CPU topology, process CPU% delta, thermal status, adaptive worker limits, zero persistent background services
  - `:performance-monitor` — lifecycle-aware telemetry aggregator, sparklines, built-in benchmark suite, report exporter
  - `:settings-module` — 9 dedicated Settings pages (Appearance, Home Screen, App Drawer, Virtual RAM, GPU, Storage, Performance Monitor, Application Manager, About NOVA OS)

## Documentation
- [Architecture & Tier A/B/C Roadmap](docs/ARCHITECTURE.md)
- [Installation & Setup Guide](docs/INSTALLATION.md)
- [Build, Verification & Performance Report](docs/PERFORMANCE_REPORT.md)
- [Custom AOSP & Kernel Integration Blueprint (Tier B/C)](docs/AOSP_INTEGRATION.md)

## Prebuilt APK
- **Release APK v1.2.0 (R8-minified, 1.3 MB):**
  - Browse file: [`releases/NOVA-OS-v1.2.0-release.apk`](releases/NOVA-OS-v1.2.0-release.apk)
  - Direct download: [Download NOVA-OS-v1.2.0-release.apk](https://github.com/pradeepnetam10999-cmyk/NOVA-OS/raw/main/releases/NOVA-OS-v1.2.0-release.apk)
  - Release notes: [GitHub Release v1.2.0](https://github.com/pradeepnetam10999-cmyk/NOVA-OS/releases/tag/v1.2.0)

### What's New in v1.2.0
- **1-Second App Open & Close Animations:** Smooth GPU-composited `1000 ms` launch overlay + return settle animation + matching Android XML activity transitions (configurable `Off / 0.3s / 0.6s / 1.0s` in Appearance).
- **Wallpaper Studio:** 6 live gradient wallpaper presets, Gallery Image picker, System Wallpaper chooser, and Quick Actions shortcut.
- **Separated Launcher vs. OS Settings:** Clean hub split into **Launcher Settings**, **OS & Virtual Hardware Settings**, and **OS System & Security**.
- **Storage-Backed Swap & `.nvd` Block Engine:** Real icon spill/restore through `VirtualSwapStore` (with hit/miss/eviction metrics and restart key-recovery fix), read-only `LinuxProcZramBridge`, and real `.nvd` block R/W + CRC32 verification (`Test R/W`).
- **Per-App Storage Stats & Maintenance JobService:** Real `StorageStatsManager` sizes (when Usage Access is granted) + idle/charging-only `NovaMaintenanceJobService` via `JobScheduler`.
- **Imported-Only Default & Real Root Check:** Continues showing only imported APKs by default, with real `su`/Magisk/KernelSU/APatch verification (zero fake root).
