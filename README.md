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
- **Release APK v1.3.0 (R8-minified, 1.3 MB):**
  - Browse file: [`releases/NOVA-OS-v1.3.0-release.apk`](releases/NOVA-OS-v1.3.0-release.apk)
  - Direct download: [Download NOVA-OS-v1.3.0-release.apk](https://github.com/pradeepnetam10999-cmyk/NOVA-OS/raw/main/releases/NOVA-OS-v1.3.0-release.apk)
  - Release notes: [GitHub Release v1.3.0](https://github.com/pradeepnetam10999-cmyk/NOVA-OS/releases/tag/v1.3.0)

### What's New in v1.3.0
- **Fixed Touch Fallthrough & Pager Conflict:** Overlays (`Settings`, `App Drawer`, `Launch Animation`) now block all background pointer events, and `HorizontalPager` scrolling is locked while any overlay is open.
- **Fixed Click vs. Slide Separation:** Replaced the hypersensitive raw `90px` vertical drag with a density-independent `72.dp` threshold, vertical dominance check (`1.75×` over horizontal drag), and `onDragCancel` reset.
- **System Back Navigation (`BackHandler`):** Pressing Android Back now steps cleanly from Settings subpage → Settings Hub → Home Screen.
- **Fixed Animation Selector + Live Preview:** Enlarged `ChipSelectorRow` buttons to `44.dp` height with high-contrast selected fills and added a live **Preview Animation** button inside Settings → Appearance.
- **Honest Android 8–15 Compatibility Note:** Explicitly states that NOVA OS is an Android Home Launcher APK (not a standalone OS/VM or root tool), supporting Android 8.0 (API 26) – Android 15 (API 35) apps via the host Android runtime.
