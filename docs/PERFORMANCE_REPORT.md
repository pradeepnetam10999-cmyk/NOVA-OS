# NOVA OS Build, Verification & Performance Report

Generated: 2026-12-31

---

## 1. Build & APK Footprint (Measured)

| Artifact | Path | Size | Notes |
|---|---|---|---|
| **Debug APK** | `app/build/outputs/apk/debug/app-debug.apk` | **8.8 MB** | Unminified, debuggable (`com.novaos.launcher.debug`, `v1.2.0`) |
| **Release APK (R8)** | `app/build/outputs/apk/release/app-release.apk` | **1.3 MB** | R8 minified, resource-shrunk, `v1.2.0` (`versionCode=3`), 4× `1000 ms` transition XMLs + Baseline Profile included |

### Native Libraries in Release APK
- `lib/arm64-v8a/libandroidx.graphics.path.so` (10,096 bytes)
- `lib/armeabi-v7a/libandroidx.graphics.path.so` (7,252 bytes)
- `lib/x86/libandroidx.graphics.path.so` (9,284 bytes)
- `lib/x86_64/libandroidx.graphics.path.so` (10,760 bytes)

### Android Manifest & Signature Verification (`aapt2` + `apksigner`)
- Package: `com.novaos.launcher`, `versionCode=3`, `versionName=1.2.0`, `minSdkVersion=26`, `targetSdkVersion=35`, `compileSdkVersion=35`
- Home Launcher intent filters verified: `CATEGORY_HOME`, `CATEGORY_DEFAULT`, `CATEGORY_LAUNCHER`
- Permissions verified: `QUERY_ALL_PACKAGES`, `REQUEST_INSTALL_PACKAGES`, `PACKAGE_USAGE_STATS`
- Services verified: `com.novaos.launcher.NovaMaintenanceJobService` (`android.permission.BIND_JOB_SERVICE`)
- `androidx.core.content.FileProvider` verified for Android Package Installer handoff
- 4 transition XML resources (`nova_app_open_enter/exit.xml`, `nova_app_close_enter/exit.xml`, `duration="1000"`) verified packaged in `res/`.

---

## 2. Unit Test Results (Measured on JVM)

| Module | Test Suite | Tests | Passed | Failures | Time |
|---|---|---:|---:|---:|---:|
| `:launcher-core` | `LauncherConfigTest` | 1 | 1 | 0 | 0.033 s |
| `:launcher-core` | `NovaFormatTest` | 3 | 3 | 0 | 0.028 s |
| `:virtual-memory-manager` | `VirtualSwapStoreTest` | 3 | 3 | 0 | 0.041 s |
| `:virtual-storage-manager` | `VirtualStorageHeaderTest` | 2 | 2 | 0 | 0.075 s |
| **Total** | | **9** | **9** | **0** | **0.177 s** |

Verified behaviors:
- Default `LauncherConfig` contract: `showOnlyImportedApps=true`, `appTransitionDurationMs=1000`, `rootAccessEnabled=false` (`LauncherConfigTest`).
- Byte, percentage, and GHz/MHz formatting & clamping (`NovaFormatTest`).
- Real `Deflater`/`Inflater` round-trip integrity, compression gain, LRU eviction, restart key recovery, and hit/miss/eviction metrics (`VirtualSwapStoreTest`).
- 36-byte `.nvd` sparse virtual disk header magic (`NOVAVDSK`), CRC32 checksum, payload block write/read round-trip, and 1-byte corruption rejection (`VirtualStorageHeaderTest`).

---

## 3. Static Checks & Build Quality
- Full multi-module Gradle build (`:app:assembleDebug :app:assembleRelease`) succeeded across all 10 modules (522 actionable tasks, 0 errors).
- `lintVitalAnalyzeRelease` / `lintVitalRelease` passed across all 10 modules.
- R8 minification & resource shrinking (`minifyReleaseWithR8`, `shrinkReleaseRes`, `optimizeReleaseResources`) passed cleanly with zero missing-class warnings.

---

## 4. Runtime Device Benchmarks (Not Executed in Headless VM)

No physical Android device or Android emulator is attached in this build environment, so live runtime FPS, cold startup milliseconds, physical RAM PSS, and flash I/O MB/s could **not** be measured here.

NOVA OS ships with an **on-device benchmark suite** built directly into **Settings → Performance Monitor → Run Full Benchmark** (and **Export Report**), which measures:
1. Cold startup time (process start to first frame draw).
2. Live `Choreographer` frame pacing (effective FPS, avg/p50/p95/p99 ms, jank count).
3. Real 1 MB swap compress/decompress timing, compression ratio, and byte-exact integrity check.
4. Real 4 MB sequential storage write/read MB/s and verification.
5. CPU prime sieve (150k) micro-benchmark + live thermal status.
