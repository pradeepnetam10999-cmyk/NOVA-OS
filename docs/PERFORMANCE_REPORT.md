# NOVA OS Build, Verification & Performance Report

Generated: 2026-12-31

---

## 1. Build & APK Footprint (Measured)

| Artifact | Path | Size | Notes |
|---|---|---|---|
| **Debug APK** | `app/build/outputs/apk/debug/app-debug.apk` | **8.7 MB** | Unminified, debuggable (`com.novaos.launcher.debug`) |
| **Release APK (R8)** | `app/build/outputs/apk/release/app-release.apk` | **1.2 MB** | R8 minified, resource-shrunk, `classes.dex` = 2.18 MB uncompressed, 67 zip entries, Baseline Profile included (`assets/dexopt/baseline.prof`) |

### Native Libraries in Release APK
- `lib/arm64-v8a/libandroidx.graphics.path.so` (10,096 bytes)
- `lib/armeabi-v7a/libandroidx.graphics.path.so` (7,252 bytes)
- `lib/x86/libandroidx.graphics.path.so` (9,284 bytes)
- `lib/x86_64/libandroidx.graphics.path.so` (10,760 bytes)

### Android Manifest & Signature Verification (`aapt2` + `apksigner`)
- Package: `com.novaos.launcher`, `versionCode=1`, `versionName=1.0.0`, `minSdkVersion=26`, `targetSdkVersion=35`, `compileSdkVersion=35`
- Home Launcher intent filters verified: `CATEGORY_HOME`, `CATEGORY_DEFAULT`, `CATEGORY_LAUNCHER`
- Permissions verified: `QUERY_ALL_PACKAGES`, `REQUEST_INSTALL_PACKAGES`, `PACKAGE_USAGE_STATS`, `EXPAND_STATUS_BAR`
- `androidx.core.content.FileProvider` verified for Android Package Installer handoff
- APK signature verified with `apksigner verify --print-certs` (signed with local Android Debug key for immediate sideload testing; replace with a release keystore for production distribution).

---

## 2. Unit Test Results (Measured on JVM)

| Module | Test Suite | Tests | Passed | Failures | Time |
|---|---|---:|---:|---:|---:|
| `:launcher-core` | `NovaFormatTest` | 3 | 3 | 0 | 0.021 s |
| `:virtual-memory-manager` | `VirtualSwapStoreTest` | 2 | 2 | 0 | 0.044 s |
| `:virtual-storage-manager` | `VirtualStorageHeaderTest` | 1 | 1 | 0 | 0.009 s |
| **Total** | | **6** | **6** | **0** | **0.074 s** |

Verified behaviors:
- Byte, percentage, and GHz/MHz formatting & clamping (`NovaFormatTest`).
- Real `Deflater`/`Inflater` round-trip integrity, compression gain (`diskBytes < logicalBytes`), LRU eviction enforcing storage cap, and full reclamation (`VirtualSwapStoreTest`).
- 36-byte `.nvd` sparse virtual disk header magic (`NOVAVDSK`), version, metadata fields, and CRC32 integrity checksum (`VirtualStorageHeaderTest`).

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
