# NOVA OS — Custom AOSP & Kernel Integration Blueprint (Tier B / Tier C)

This document maps out how to move NOVA OS from a **Tier A standard Android APK** into a **privileged system launcher (Tier B)** and finally a **custom AOSP-based operating system (Tier C)**.

---

## 1. Existing Ready Contracts in Code
- `com.novaos.launcher.core.aosp.NovaOsPrivilegedBridge` — Binder/AIDL-ready contract for cross-process PSS accounting, package cache clearing, `.nvd` disk mounting, and `zram` sizing.
- `com.novaos.vmem.KernelZramBridge` / `LinuxProcZramBridge` — Read-only `/sys/block/zram0` and `/proc/swaps` inspection; swap-in a privileged writer in AOSP.
- `com.novaos.appmanager.AppExecutionEnvironment` — Plugs into Android's ART runtime today; extensible for custom container/runtime integration in AOSP.
- `com.novaos.appmanager.RootAccessManager` — Honest `su`/Magisk/KernelSU/APatch detector and `su -c id` verifier.

---

## 2. Tier B — Privileged System App Integration

Place the platform-signed APK in `/system_ext/priv-app/NovaOS/NovaOS.apk` and ship:

### `etc/permissions/privapp-permissions-novaos.xml`
```xml
<permissions>
    <privapp-permissions package="com.novaos.launcher">
        <permission name="android.permission.DUMP" />
        <permission name="android.permission.PACKAGE_USAGE_STATS" />
        <permission name="android.permission.CLEAR_APP_CACHE" />
        <permission name="android.permission.DELETE_CACHE_FILES" />
        <permission name="android.permission.STATUS_BAR" />
        <permission name="android.permission.MANAGE_ACTIVITY_TASKS" />
    </privapp-permissions>
</permissions>
```

---

## 3. Tier C — Custom AOSP / Linux Kernel Blueprint

### `init.novaos.rc` (zram & Backing Swapfile)
```rc
on late-fs
    write /sys/block/zram0/comp_algorithm lz4
    swapon_all /vendor/etc/fstab.novaos
```

### Mounting `.nvd` Virtual Disks via `vold` / Loopback
The `.nvd` container header format (`"NOVAVDSK"`, 36 bytes, CRC32-verified) + payload block format (`"NBLK"`, 16-byte meta + payload + CRC32) lives in `:virtual-storage-manager`. In AOSP:
1. Bind a privileged `novaos_vdiskd` daemon to `NovaOsPrivilegedBridge.mountVirtualDisk(imagePath, mountPoint)`.
2. Attach loopback device or FUSE daemon to the payload region.
3. Enforce SELinux type `nova_vdisk_file` with strict `neverallow` rules against untrusted apps.

### Important Security Note
Never disable Android Verified Boot (AVB) or SELinux enforcing mode in production builds, and never grant arbitrary `su` root to third-party apps silently.
