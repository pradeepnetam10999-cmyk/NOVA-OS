package com.novaos.launcher.core.prefs

import android.content.Context
import android.content.SharedPreferences
import com.novaos.launcher.core.model.AccentPreset
import com.novaos.launcher.core.model.ClockStyle
import com.novaos.launcher.core.model.DrawerSortMode
import com.novaos.launcher.core.model.GestureAction
import com.novaos.launcher.core.model.IconShapeStyle
import com.novaos.launcher.core.model.LauncherConfig
import com.novaos.launcher.core.model.RenderProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Zero-overhead SharedPreferences-backed configuration repository exposed via StateFlow.
 * Avoids heavy DataStore/Proto dependencies while keeping writes asynchronous (apply()).
 */
class LauncherPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(readConfig())
    val config: StateFlow<LauncherConfig> = _config.asStateFlow()

    fun current(): LauncherConfig = _config.value

    fun update(transform: (LauncherConfig) -> LauncherConfig) {
        val next = transform(_config.value)
        val sanitized = next.copy(
            vramTargetGb = next.vramTargetGb.coerceIn(1, 20),
            homeColumns = next.homeColumns.coerceIn(3, 6),
            homeRows = next.homeRows.coerceIn(3, 6),
            drawerColumns = next.drawerColumns.coerceIn(3, 6),
            iconSizeDp = next.iconSizeDp.coerceIn(40, 68),
            glassOpacity = next.glassOpacity.coerceIn(0.25f, 0.95f),
            dockMaxIcons = next.dockMaxIcons.coerceIn(3, 5),
            appTransitionDurationMs = next.appTransitionDurationMs.coerceIn(0, 1500),
            wallpaperPresetIndex = next.wallpaperPresetIndex.coerceIn(0, 5)
        )
        _config.value = sanitized
        persist(sanitized)
    }

    fun recordAppLaunch(packageName: String) {
        val map = getLaunchTimestamps().toMutableMap()
        map[packageName] = System.currentTimeMillis()
        // Cap history to 120 most recent packages to keep preferences tiny.
        val trimmed = map.entries
            .sortedByDescending { it.value }
            .take(120)
            .joinToString(";") { "${it.key}=${it.value}" }
        prefs.edit().putString(KEY_RECENT_LAUNCHES, trimmed).apply()
    }

    fun getLaunchTimestamps(): Map<String, Long> {
        val raw = prefs.getString(KEY_RECENT_LAUNCHES, "").orEmpty()
        if (raw.isBlank()) return emptyMap()
        return raw.split(";")
            .mapNotNull { entry ->
                val idx = entry.lastIndexOf('=')
                if (idx <= 0) return@mapNotNull null
                val pkg = entry.substring(0, idx)
                val ts = entry.substring(idx + 1).toLongOrNull() ?: return@mapNotNull null
                pkg to ts
            }
            .toMap()
    }

    fun toggleHiddenApp(packageName: String) {
        update { cfg ->
            val updated = cfg.hiddenPackages.toMutableSet()
            if (!updated.add(packageName)) updated.remove(packageName)
            cfg.copy(hiddenPackages = updated)
        }
    }

    fun toggleDockApp(packageName: String) {
        update { cfg ->
            val updated = cfg.dockPackages.toMutableList()
            if (updated.contains(packageName)) {
                updated.remove(packageName)
            } else {
                if (updated.size >= cfg.dockMaxIcons) updated.removeAt(updated.lastIndex)
                updated.add(packageName)
            }
            cfg.copy(dockPackages = updated)
        }
    }

    fun toggleHomePin(packageName: String) {
        update { cfg ->
            val updated = cfg.pinnedHomePackages.toMutableList()
            if (updated.contains(packageName)) {
                updated.remove(packageName)
            } else {
                val max = cfg.homeColumns * cfg.homeRows
                if (updated.size < max) updated.add(packageName)
            }
            cfg.copy(pinnedHomePackages = updated)
        }
    }

    fun markImportedPackage(packageName: String) {
        if (packageName.isBlank() || packageName == "unknown") return
        update { cfg ->
            val updatedImported = cfg.importedPackages + packageName
            val updatedHome = if (packageName !in cfg.pinnedHomePackages && cfg.pinnedHomePackages.size < cfg.homeColumns * cfg.homeRows) {
                cfg.pinnedHomePackages + packageName
            } else cfg.pinnedHomePackages
            cfg.copy(
                importedPackages = updatedImported,
                pinnedHomePackages = updatedHome
            )
        }
    }

    fun removeImportedPackage(packageName: String) {
        update { cfg ->
            cfg.copy(
                importedPackages = cfg.importedPackages - packageName,
                pinnedHomePackages = cfg.pinnedHomePackages - packageName,
                dockPackages = cfg.dockPackages - packageName
            )
        }
    }

    fun seedDefaultsIfEmpty(installedPackages: List<String>) {
        val cfg = _config.value
        if (cfg.showOnlyImportedApps) return
        if (cfg.dockPackages.isNotEmpty() || cfg.pinnedHomePackages.isNotEmpty()) return
        val dockDefaults = pickPreferred(
            installedPackages,
            listOf("dialer", "phone", "messaging", "mms", "sms", "chrome", "browser", "camera", "settings"),
            limit = cfg.dockMaxIcons
        )
        val homeDefaults = pickPreferred(
            installedPackages.filterNot { it in dockDefaults },
            listOf("gallery", "photos", "maps", "music", "youtube", "clock", "calendar", "files", "calculator", "play", "store", "mail", "gmail"),
            limit = (cfg.homeColumns * 2).coerceAtMost(8)
        )
        val finalHome = if (homeDefaults.size < 4) {
            (homeDefaults + installedPackages.filterNot { it in dockDefaults || it in homeDefaults }).take(8)
        } else {
            homeDefaults
        }
        val finalDock = if (dockDefaults.size < 3) {
            (dockDefaults + installedPackages.filterNot { it in dockDefaults }).take(cfg.dockMaxIcons)
        } else {
            dockDefaults
        }
        update { it.copy(dockPackages = finalDock, pinnedHomePackages = finalHome) }
    }

    private fun pickPreferred(pool: List<String>, keywords: List<String>, limit: Int): List<String> {
        val result = mutableListOf<String>()
        for (kw in keywords) {
            val match = pool.firstOrNull { pkg ->
                pkg.lowercase().contains(kw) && pkg !in result
            }
            if (match != null) {
                result.add(match)
                if (result.size >= limit) break
            }
        }
        return result
    }

    private fun readConfig(): LauncherConfig {
        return LauncherConfig(
            amoledDark = prefs.getBoolean(KEY_AMOLED_DARK, true),
            accentPreset = enumByName(prefs.getString(KEY_ACCENT, null), AccentPreset.NOVA_CYAN),
            iconShape = enumByName(prefs.getString(KEY_ICON_SHAPE, null), IconShapeStyle.SQUIRCLE),
            iconSizeDp = prefs.getInt(KEY_ICON_SIZE, 52),
            showHomeLabels = prefs.getBoolean(KEY_SHOW_HOME_LABELS, true),
            glassOpacity = prefs.getFloat(KEY_GLASS_OPACITY, 0.72f),
            wallpaperUri = prefs.getString(KEY_WALLPAPER_URI, null)?.takeIf { it.isNotBlank() },
            wallpaperPresetIndex = prefs.getInt(KEY_WALLPAPER_PRESET, 0).coerceIn(0, 5),
            appTransitionDurationMs = prefs.getInt(KEY_APP_TRANSITION_MS, 1000).coerceIn(0, 1500),
            homeColumns = prefs.getInt(KEY_HOME_COLS, 4),
            homeRows = prefs.getInt(KEY_HOME_ROWS, 5),
            clockStyle = enumByName(prefs.getString(KEY_CLOCK_STYLE, null), ClockStyle.MINIMAL_24H),
            showSeconds = prefs.getBoolean(KEY_SHOW_SECONDS, false),
            showWeatherPlaceholder = prefs.getBoolean(KEY_SHOW_WEATHER, true),
            weatherCityLabel = prefs.getString(KEY_WEATHER_CITY, "Bengaluru (Demo)") ?: "Bengaluru (Demo)",
            showSearchBar = prefs.getBoolean(KEY_SHOW_SEARCH, true),
            showDock = prefs.getBoolean(KEY_SHOW_DOCK, true),
            dockMaxIcons = prefs.getInt(KEY_DOCK_MAX, 5),
            swipeUpAction = enumByName(prefs.getString(KEY_SWIPE_UP, null), GestureAction.OPEN_DRAWER),
            swipeDownAction = enumByName(prefs.getString(KEY_SWIPE_DOWN, null), GestureAction.OPEN_QUICK_ACTIONS),
            pinnedHomePackages = readList(KEY_HOME_PINS),
            dockPackages = readList(KEY_DOCK_PINS),
            drawerColumns = prefs.getInt(KEY_DRAWER_COLS, 4),
            drawerSortMode = enumByName(prefs.getString(KEY_DRAWER_SORT, null), DrawerSortMode.ALPHABETICAL),
            showDrawerCategories = prefs.getBoolean(KEY_DRAWER_CATEGORIES, true),
            showHiddenApps = prefs.getBoolean(KEY_SHOW_HIDDEN, false),
            autoCloseDrawerOnLaunch = prefs.getBoolean(KEY_AUTO_CLOSE_DRAWER, true),
            hiddenPackages = prefs.getStringSet(KEY_HIDDEN_APPS, emptySet())?.toSet().orEmpty(),
            showOnlyImportedApps = prefs.getBoolean(KEY_ONLY_IMPORTED, true),
            importedPackages = prefs.getStringSet(KEY_IMPORTED_APPS, emptySet())?.toSet().orEmpty(),
            vramTargetGb = prefs.getInt(KEY_VRAM_TARGET_GB, 4).coerceIn(1, 20),
            vramCompressionEnabled = prefs.getBoolean(KEY_VRAM_COMPRESSION, true),
            renderProfile = enumByName(prefs.getString(KEY_RENDER_PROFILE, null), RenderProfile.BALANCED),
            backgroundOptimizationEnabled = prefs.getBoolean(KEY_BG_OPT, true),
            rootAccessEnabled = prefs.getBoolean(KEY_ROOT_ACCESS, false)
        )
    }

    private fun persist(cfg: LauncherConfig) {
        prefs.edit()
            .putBoolean(KEY_AMOLED_DARK, cfg.amoledDark)
            .putString(KEY_ACCENT, cfg.accentPreset.name)
            .putString(KEY_ICON_SHAPE, cfg.iconShape.name)
            .putInt(KEY_ICON_SIZE, cfg.iconSizeDp)
            .putBoolean(KEY_SHOW_HOME_LABELS, cfg.showHomeLabels)
            .putFloat(KEY_GLASS_OPACITY, cfg.glassOpacity)
            .putString(KEY_WALLPAPER_URI, cfg.wallpaperUri.orEmpty())
            .putInt(KEY_WALLPAPER_PRESET, cfg.wallpaperPresetIndex)
            .putInt(KEY_APP_TRANSITION_MS, cfg.appTransitionDurationMs)
            .putInt(KEY_HOME_COLS, cfg.homeColumns)
            .putInt(KEY_HOME_ROWS, cfg.homeRows)
            .putString(KEY_CLOCK_STYLE, cfg.clockStyle.name)
            .putBoolean(KEY_SHOW_SECONDS, cfg.showSeconds)
            .putBoolean(KEY_SHOW_WEATHER, cfg.showWeatherPlaceholder)
            .putString(KEY_WEATHER_CITY, cfg.weatherCityLabel)
            .putBoolean(KEY_SHOW_SEARCH, cfg.showSearchBar)
            .putBoolean(KEY_SHOW_DOCK, cfg.showDock)
            .putInt(KEY_DOCK_MAX, cfg.dockMaxIcons)
            .putString(KEY_SWIPE_UP, cfg.swipeUpAction.name)
            .putString(KEY_SWIPE_DOWN, cfg.swipeDownAction.name)
            .putString(KEY_HOME_PINS, cfg.pinnedHomePackages.joinToString(","))
            .putString(KEY_DOCK_PINS, cfg.dockPackages.joinToString(","))
            .putInt(KEY_DRAWER_COLS, cfg.drawerColumns)
            .putString(KEY_DRAWER_SORT, cfg.drawerSortMode.name)
            .putBoolean(KEY_DRAWER_CATEGORIES, cfg.showDrawerCategories)
            .putBoolean(KEY_SHOW_HIDDEN, cfg.showHiddenApps)
            .putBoolean(KEY_AUTO_CLOSE_DRAWER, cfg.autoCloseDrawerOnLaunch)
            .putStringSet(KEY_HIDDEN_APPS, HashSet(cfg.hiddenPackages))
            .putBoolean(KEY_ONLY_IMPORTED, cfg.showOnlyImportedApps)
            .putStringSet(KEY_IMPORTED_APPS, HashSet(cfg.importedPackages))
            .putInt(KEY_VRAM_TARGET_GB, cfg.vramTargetGb)
            .putBoolean(KEY_VRAM_COMPRESSION, cfg.vramCompressionEnabled)
            .putString(KEY_RENDER_PROFILE, cfg.renderProfile.name)
            .putBoolean(KEY_BG_OPT, cfg.backgroundOptimizationEnabled)
            .putBoolean(KEY_ROOT_ACCESS, cfg.rootAccessEnabled)
            .apply()
    }

    private fun readList(key: String): List<String> {
        val raw = prefs.getString(key, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(",").filter { it.isNotBlank() }
    }

    private inline fun <reified T : Enum<T>> enumByName(name: String?, fallback: T): T {
        if (name == null) return fallback
        return runCatching { enumValueOf<T>(name) }.getOrDefault(fallback)
    }

    companion object {
        private const val PREFS_NAME = "nova_os_prefs"
        private const val KEY_AMOLED_DARK = "amoled_dark"
        private const val KEY_ACCENT = "accent_preset"
        private const val KEY_ICON_SHAPE = "icon_shape"
        private const val KEY_ICON_SIZE = "icon_size_dp"
        private const val KEY_SHOW_HOME_LABELS = "show_home_labels"
        private const val KEY_GLASS_OPACITY = "glass_opacity"
        private const val KEY_WALLPAPER_URI = "wallpaper_uri"
        private const val KEY_WALLPAPER_PRESET = "wallpaper_preset"
        private const val KEY_APP_TRANSITION_MS = "app_transition_ms"
        private const val KEY_HOME_COLS = "home_cols"
        private const val KEY_HOME_ROWS = "home_rows"
        private const val KEY_CLOCK_STYLE = "clock_style"
        private const val KEY_SHOW_SECONDS = "show_seconds"
        private const val KEY_SHOW_WEATHER = "show_weather"
        private const val KEY_WEATHER_CITY = "weather_city"
        private const val KEY_SHOW_SEARCH = "show_search"
        private const val KEY_SHOW_DOCK = "show_dock"
        private const val KEY_DOCK_MAX = "dock_max"
        private const val KEY_SWIPE_UP = "swipe_up"
        private const val KEY_SWIPE_DOWN = "swipe_down"
        private const val KEY_HOME_PINS = "home_pins"
        private const val KEY_DOCK_PINS = "dock_pins"
        private const val KEY_DRAWER_COLS = "drawer_cols"
        private const val KEY_DRAWER_SORT = "drawer_sort"
        private const val KEY_DRAWER_CATEGORIES = "drawer_categories"
        private const val KEY_SHOW_HIDDEN = "show_hidden"
        private const val KEY_AUTO_CLOSE_DRAWER = "auto_close_drawer"
        private const val KEY_HIDDEN_APPS = "hidden_apps"
        private const val KEY_ONLY_IMPORTED = "only_imported_apps"
        private const val KEY_IMPORTED_APPS = "imported_apps"
        private const val KEY_RECENT_LAUNCHES = "recent_launches"
        private const val KEY_VRAM_TARGET_GB = "vram_target_gb"
        private const val KEY_VRAM_COMPRESSION = "vram_compression"
        private const val KEY_RENDER_PROFILE = "render_profile"
        private const val KEY_BG_OPT = "bg_opt"
        private const val KEY_ROOT_ACCESS = "root_access_enabled"
    }
}
