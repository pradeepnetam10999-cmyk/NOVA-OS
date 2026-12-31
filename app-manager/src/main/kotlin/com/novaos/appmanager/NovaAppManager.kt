package com.novaos.appmanager

import android.app.AppOpsManager
import android.app.role.RoleManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.storage.StorageManager
import android.provider.Settings
import android.util.LruCache
import androidx.core.content.FileProvider
import com.novaos.launcher.core.aosp.StorageSwapSink
import java.io.ByteArrayOutputStream
import com.novaos.launcher.core.model.AppCategory
import com.novaos.launcher.core.model.CapabilityDescriptor
import com.novaos.launcher.core.model.CapabilityTier
import com.novaos.launcher.core.prefs.LauncherPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

data class InstalledApp(
    val packageName: String,
    val activityName: String,
    val label: String,
    val category: AppCategory,
    val versionName: String,
    val isSystemApp: Boolean,
    val lastLaunchedMs: Long,
    val installTimeMs: Long
)

data class ImportedApkInfo(
    val localFile: File,
    val fileName: String,
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Long,
    val sizeBytes: Long,
    val sha256Short: String,
    val requestedPermissionsCount: Int,
    val isValid: Boolean,
    val errorMessage: String? = null
)

/**
 * Extensible contract for future AOSP custom runtime / isolated app container execution.
 * Standard Android APKs MUST delegate installation and execution to Android's PackageInstaller + ART.
 */
interface AppExecutionEnvironment {
    val environmentName: String
    val supportsIsolatedPhysicalMemory: Boolean
    fun launch(context: Context, app: InstalledApp): Boolean
}

class AndroidRuntimeEnvironment : AppExecutionEnvironment {
    override val environmentName: String = "Android ART Runtime (Standard PackageManager)"
    override val supportsIsolatedPhysicalMemory: Boolean = false

    override fun launch(context: Context, app: InstalledApp): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                component = ComponentName(app.packageName, app.activityName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            context.startActivity(intent)
            true
        }.getOrElse {
            val fallback = context.packageManager.getLaunchIntentForPackage(app.packageName)
            if (fallback != null) {
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(fallback)
                true
            } else {
                false
            }
        }
    }
}

/**
 * Manages installed app discovery, bounded icon caching, categories, recent usage,
 * and SAF -> FileProvider -> Android Package Installer APK import flow.
 */
data class AppStorageInfo(
    val appBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long,
    val totalBytes: Long
)

class NovaAppManager(
    context: Context,
    private val preferences: LauncherPreferences,
    private val executionEnv: AppExecutionEnvironment = AndroidRuntimeEnvironment(),
    private val swapSink: StorageSwapSink? = null
) {
    private val appContext = context.applicationContext
    private val pm: PackageManager = appContext.packageManager
    private val launcherApps = appContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
    private val importedDir = File(appContext.filesDir, "imported_apks").apply { mkdirs() }
    val rootManager = RootAccessManager(appContext)

    private val _apps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val apps: StateFlow<List<InstalledApp>> = _apps.asStateFlow()

    private val _importedApks = MutableStateFlow<List<ImportedApkInfo>>(emptyList())
    val importedApks: StateFlow<List<ImportedApkInfo>> = _importedApks.asStateFlow()

    // Bounded LruCache (~6 MB max) for crisp, fast icon rendering with zero Glide/Coil bloat.
    private val iconCache = object : LruCache<String, Bitmap>(6 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    private var callbackRegistered = false
    private val launcherCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String?, user: UserHandle?) {
            packageName?.let { iconCache.remove(it) }
            refreshAsync()
        }

        override fun onPackageAdded(packageName: String?, user: UserHandle?) {
            refreshAsync()
        }

        override fun onPackageChanged(packageName: String?, user: UserHandle?) {
            packageName?.let { iconCache.remove(it) }
            refreshAsync()
        }

        override fun onPackagesAvailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) {
            refreshAsync()
        }

        override fun onPackagesUnavailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) {
            refreshAsync()
        }
    }

    private var onChangeCallback: (() -> Unit)? = null

    fun registerPackageObserver(onChange: () -> Unit) {
        onChangeCallback = onChange
        if (!callbackRegistered) {
            runCatching {
                launcherApps.registerCallback(launcherCallback, Handler(Looper.getMainLooper()))
                callbackRegistered = true
            }
        }
    }

    fun unregisterPackageObserver() {
        if (callbackRegistered) {
            runCatching { launcherApps.unregisterCallback(launcherCallback) }
            callbackRegistered = false
        }
        onChangeCallback = null
    }

    private fun refreshAsync() {
        onChangeCallback?.invoke()
    }

    suspend fun loadInstalledApps(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(mainIntent, 0)
        val localRecents = preferences.getLaunchTimestamps()
        val systemRecents = queryUsageRecentsIfPermitted()
        val ownPackage = appContext.packageName

        val list = resolved
            .filter { it.activityInfo != null && it.activityInfo.packageName != ownPackage }
            .distinctBy { "${it.activityInfo.packageName}/${it.activityInfo.name}" }
            .map { ri ->
                val ai = ri.activityInfo
                val appInfo = ai.applicationInfo
                val pkg = ai.packageName
                val label = ri.loadLabel(pm)?.toString().orEmpty().ifBlank { pkg }
                val pkgInfo = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()
                val version = pkgInfo?.versionName ?: "—"
                val isSys = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val lastUsed = maxOf(localRecents[pkg] ?: 0L, systemRecents[pkg] ?: 0L)
                InstalledApp(
                    packageName = pkg,
                    activityName = ai.name,
                    label = label,
                    category = categorize(appInfo, pkg, label),
                    versionName = version,
                    isSystemApp = isSys,
                    lastLaunchedMs = lastUsed,
                    installTimeMs = pkgInfo?.firstInstallTime ?: 0L
                )
            }
            .sortedBy { it.label.lowercase() }

        preferences.seedDefaultsIfEmpty(list.map { it.packageName })
        _apps.value = list
        list
    }

    suspend fun loadIconBitmap(packageName: String, sizePx: Int = 128): Bitmap? = withContext(Dispatchers.IO) {
        iconCache.get(packageName)?.let { return@withContext it }
        val swapKey = "icon_$packageName"
        // Try restoring compressed launcher icon snapshot from device storage swap pool first.
        swapSink?.read(swapKey)?.let { bytes ->
            val decoded = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
            if (decoded != null) {
                iconCache.put(packageName, decoded)
                return@withContext decoded
            }
        }
        val drawable = runCatching { pm.getApplicationIcon(packageName) }.getOrNull() ?: return@withContext null
        val bitmap = drawableToBitmap(drawable, sizePx.coerceIn(64, 192))
        iconCache.put(packageName, bitmap)
        // Spill compressed PNG copy into VirtualSwapStore on device storage.
        swapSink?.let { sink ->
            runCatching {
                val out = ByteArrayOutputStream(4096)
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
                sink.write(swapKey, out.toByteArray())
            }
        }
        bitmap
    }

    /**
     * Queries real per-app APK, data, and cache sizes using Android's StorageStatsManager.
     * Requires the user to grant optional Usage Access permission.
     */
    suspend fun queryPerAppStorage(packageName: String): AppStorageInfo? = withContext(Dispatchers.IO) {
        if (!hasUsageStatsPermission()) return@withContext null
        runCatching {
            val ssm = appContext.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
            val stats = ssm.queryStatsForPackage(
                StorageManager.UUID_DEFAULT,
                packageName,
                Process.myUserHandle()
            )
            val appB = stats.appBytes
            val dataB = stats.dataBytes
            val cacheB = stats.cacheBytes
            AppStorageInfo(
                appBytes = appB,
                dataBytes = dataB,
                cacheBytes = cacheB,
                totalBytes = appB + dataB + cacheB
            )
        }.getOrNull()
    }

    fun getCachedIcon(packageName: String): Bitmap? = iconCache.get(packageName)

    fun trimIconCache(aggressive: Boolean) {
        if (aggressive) iconCache.evictAll() else iconCache.trimToSize(2 * 1024)
    }

    fun launchApp(app: InstalledApp): Boolean {
        val launched = executionEnv.launch(appContext, app)
        if (launched) {
            preferences.recordAppLaunch(app.packageName)
            val now = System.currentTimeMillis()
            _apps.value = _apps.value.map {
                if (it.packageName == app.packageName) it.copy(lastLaunchedMs = now) else it
            }
        }
        return launched
    }

    fun openAppInfo(packageName: String) {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        }
    }

    fun uninstallApp(packageName: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        }
    }

    fun isDefaultLauncher(): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val res = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return res?.activityInfo?.packageName == appContext.packageName
    }

    fun createDefaultHomeIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = appContext.getSystemService(Context.ROLE_SERVICE) as RoleManager
            if (roleManager.isRoleAvailable(RoleManager.ROLE_HOME) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_HOME)
            ) {
                roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME)
            } else {
                Intent(Settings.ACTION_HOME_SETTINGS)
            }
        } else {
            Intent(Settings.ACTION_HOME_SETTINGS)
        }
    }

    fun hasUsageStatsPermission(): Boolean {
        return runCatching {
            val appOps = appContext.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    appContext.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    appContext.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    fun openUsageAccessSettings() {
        runCatching {
            appContext.startActivity(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            pm.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallUnknownAppsSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:${appContext.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(intent)
            }
        }
    }

    suspend fun importApkFromUri(uri: Uri): Result<ImportedApkInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = "nova_import_${System.currentTimeMillis()}.apk"
            val target = File(importedDir, fileName)
            val digest = MessageDigest.getInstance("SHA-256")

            appContext.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                    }
                }
            } ?: error("Unable to read selected APK stream")

            val shaShort = digest.digest().take(8).joinToString("") { "%02x".format(it) }
            val info = parseApkFile(target, shaShort)
            if (info.isValid) {
                preferences.markImportedPackage(info.packageName)
            }
            refreshImportedApks()
            info
        }
    }

    suspend fun refreshImportedApks(): List<ImportedApkInfo> = withContext(Dispatchers.IO) {
        val list = importedDir.listFiles { f -> f.isFile && f.name.endsWith(".apk") }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file -> parseApkFile(file, sha256Short(file)) }
            .orEmpty()
        _importedApks.value = list
        list
    }

    fun installImportedApk(apkInfo: ImportedApkInfo): Boolean {
        if (!apkInfo.isValid || !apkInfo.localFile.exists()) return false
        preferences.markImportedPackage(apkInfo.packageName)
        if (!canRequestPackageInstalls()) {
            openInstallUnknownAppsSettings()
            return false
        }
        return runCatching {
            val authority = "${appContext.packageName}.fileprovider"
            val contentUri = FileProvider.getUriForFile(appContext, authority, apkInfo.localFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun deleteImportedApk(apkInfo: ImportedApkInfo) {
        if (apkInfo.localFile.exists()) apkInfo.localFile.delete()
        _importedApks.value = _importedApks.value.filterNot { it.localFile == apkInfo.localFile }
    }

    fun capabilities(): List<CapabilityDescriptor> = listOf(
        CapabilityDescriptor(
            name = "Installed App Detection, Categories & Launching",
            tier = CapabilityTier.TIER_A_APP_SPACE,
            implemented = true,
            detail = "PackageManager + LauncherApps live observer + bounded LruCache icons."
        ),
        CapabilityDescriptor(
            name = "APK Import, Inspection & Standard Package Installer",
            tier = CapabilityTier.TIER_A_APP_SPACE,
            implemented = true,
            detail = "SAF picker -> metadata/SHA-256 verification -> FileProvider -> Android PackageInstaller."
        ),
        CapabilityDescriptor(
            name = "Optional System Usage Stats (Recents)",
            tier = CapabilityTier.TIER_B_PRIVILEGED,
            implemented = hasUsageStatsPermission(),
            detail = "Works when user enables Usage Access; falls back to local launch history otherwise."
        ),
        CapabilityDescriptor(
            name = "Silent App Install / Isolated Execution Runtime",
            tier = CapabilityTier.TIER_C_AOSP_KERNEL,
            implemented = false,
            detail = "Requires privileged INSTALL_PACKAGES or custom AOSP runtime/container integration."
        )
    )

    private fun parseApkFile(file: File, shaShort: String): ImportedApkInfo {
        val archive: PackageInfo? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    file.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_PERMISSIONS)
            }
        }.getOrNull()

        if (archive == null) {
            return ImportedApkInfo(
                localFile = file,
                fileName = file.name,
                packageName = "unknown",
                appLabel = file.name,
                versionName = "—",
                versionCode = 0L,
                sizeBytes = file.length(),
                sha256Short = shaShort,
                requestedPermissionsCount = 0,
                isValid = false,
                errorMessage = "Invalid or corrupted APK archive"
            )
        }

        val appInfo = archive.applicationInfo?.apply {
            sourceDir = file.absolutePath
            publicSourceDir = file.absolutePath
        }
        val label = appInfo?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() }
            ?: archive.packageName
        val verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archive.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            archive.versionCode.toLong()
        }

        return ImportedApkInfo(
            localFile = file,
            fileName = file.name,
            packageName = archive.packageName,
            appLabel = label,
            versionName = archive.versionName ?: "1.0",
            versionCode = verCode,
            sizeBytes = file.length(),
            sha256Short = shaShort,
            requestedPermissionsCount = archive.requestedPermissions?.size ?: 0,
            isValid = true
        )
    }

    private fun sha256Short(file: File): String = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().take(8).joinToString("") { "%02x".format(it) }
    }.getOrDefault("0000000000000000")

    private fun queryUsageRecentsIfPermitted(): Map<String, Long> {
        if (!hasUsageStatsPermission()) return emptyMap()
        return runCatching {
            val usm = appContext.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val now = System.currentTimeMillis()
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_WEEKLY, now - 7L * 24 * 3600 * 1000, now)
            stats.associate { it.packageName to it.lastTimeUsed }
        }.getOrDefault(emptyMap())
    }

    private fun categorize(appInfo: ApplicationInfo, pkg: String, label: String): AppCategory {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            when (appInfo.category) {
                ApplicationInfo.CATEGORY_GAME -> return AppCategory.GAMES
                ApplicationInfo.CATEGORY_SOCIAL -> return AppCategory.COMMUNICATION
                ApplicationInfo.CATEGORY_AUDIO,
                ApplicationInfo.CATEGORY_VIDEO,
                ApplicationInfo.CATEGORY_IMAGE -> return AppCategory.MEDIA
                ApplicationInfo.CATEGORY_PRODUCTIVITY,
                ApplicationInfo.CATEGORY_NEWS -> return AppCategory.PRODUCTIVITY
                ApplicationInfo.CATEGORY_MAPS -> return AppCategory.UTILITIES
            }
        }
        val key = "$pkg $label".lowercase()
        return when {
            listOf("chat", "whatsapp", "telegram", "signal", "sms", "mms", "dialer", "phone", "contacts", "mail", "gmail", "social", "instagram", "facebook", "twitter").any { it in key } -> AppCategory.COMMUNICATION
            listOf("music", "spotify", "youtube", "video", "camera", "gallery", "photos", "player", "podcast", "netflix", "radio").any { it in key } -> AppCategory.MEDIA
            listOf("docs", "sheets", "notes", "keep", "calendar", "drive", "pdf", "office", "notion", "tasks", "word").any { it in key } -> AppCategory.PRODUCTIVITY
            listOf("game", "playgames", "unity", "roblox", "minecraft", "chess", "puzzle").any { it in key } -> AppCategory.GAMES
            listOf("bank", "pay", "wallet", "upi", "finance", "crypto", "stock").any { it in key } -> AppCategory.FINANCE
            listOf("shop", "amazon", "flipkart", "store", "market", "cart").any { it in key } -> AppCategory.SHOPPING
            listOf("settings", "systemui", "android", "launcher", "telecom", "Stk").any { it in key } ||
                (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 -> AppCategory.SYSTEM
            listOf("calc", "clock", "files", "browser", "chrome", "maps", "weather", "compass", "scanner", "torch").any { it in key } -> AppCategory.UTILITIES
            else -> AppCategory.OTHER
        }
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            val bmp = drawable.bitmap
            return if (bmp.width <= sizePx * 2 && bmp.height <= sizePx * 2) {
                bmp
            } else {
                Bitmap.createScaledBitmap(bmp, sizePx, sizePx, true)
            }
        }
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }
}
