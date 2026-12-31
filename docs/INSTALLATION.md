# NOVA OS Installation & Setup Guide

## Requirements
- Android 8.0 (API 26) or newer (tested against `compileSdk 35` / `targetSdk 35`).
- Physical device or Android emulator with ADB debugging enabled.

---

## 1. Install the APK

### Option A: Using ADB (Recommended)
```bash
# Install the debug APK
adb install -r NovaOS/app/build/outputs/apk/debug/app-debug.apk

# Or install the R8-minified release APK (if built)
adb install -r NovaOS/app/build/outputs/apk/release/app-release.apk
```

### Option B: Direct Sideload on Device
1. Transfer `app-debug.apk` (or `app-release.apk`) to your Android device.
2. Open the APK from your File Manager.
3. If prompted, enable **Install unknown apps** for your File Manager and tap **Install**.

---

## 2. Set NOVA OS as Your Default Home Launcher

1. Open **NOVA OS** from the app drawer, or press the **Home** button and pick **NOVA OS → Always**.
2. Alternatively, inside NOVA OS:
   - Tap the **Settings** gear icon (top right of Home Screen).
   - Tap **Set Default** on the top banner (or go to **Application Manager → Set Default Home**).
3. On Android 10+, this triggers the system `ROLE_HOME` dialog. On older devices, it opens **Default Home App** settings.

---

## 3. Optional Permissions & Workflows

- **Usage Access (Optional):** Go to **Settings → Application Manager → Usage Access** to enable richer **Recently Used** app ordering via `UsageStatsManager`. Without it, NOVA OS uses its own private launch-history timestamps.
- **APK Import & Package Installer:** Go to **Settings → Application Manager → Import APK** (or Quick Actions → **Import APK**). NOVA OS validates the APK metadata and SHA-256 fingerprint, then launches Android's official **Package Installer**. You will be asked to grant **Install unknown apps** permission to NOVA OS the first time.
- **Custom Wallpaper:** Go to **Settings → Appearance → Pick Image** to select any photo via the system document picker with persistent read access.

---

## 4. Basic Launcher Navigation

- **Swipe Up:** Open App Drawer (customizable in **Settings → Home Screen**).
- **Swipe Down:** Open Quick Actions & System Shortcuts Sheet (customizable to attempt expanding the system notification shade).
- **Swipe Left:** Open the live **NOVA Hardware & Telemetry Hub** page.
- **Long-Press Any App Icon:** Pin/Unpin Home, Pin/Unpin Bottom Dock (up to 5 icons), Hide/Unhide, App Info, or Uninstall.

---

## 5. Building From Source

```bash
cd /home/antigravity/NovaOS

# Run JVM unit tests
gradle :launcher-core:testDebugUnitTest \
       :virtual-memory-manager:testDebugUnitTest \
       :virtual-storage-manager:testDebugUnitTest

# Build debug APK
gradle :app:assembleDebug

# Build R8-shrunk release APK
gradle :app:assembleRelease
```

> Note: `local.properties` points to `sdk.dir=/opt/android-sdk`. Update this path if building on another workstation.
