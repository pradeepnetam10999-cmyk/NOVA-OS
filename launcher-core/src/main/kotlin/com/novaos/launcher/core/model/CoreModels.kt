package com.novaos.launcher.core.model

/**
 * Classifies every NOVA OS capability by the privilege level required to implement it honestly.
 */
enum class CapabilityTier(val code: String, val label: String, val summary: String) {
    TIER_A_APP_SPACE(
        code = "TIER A",
        label = "Standard Android APK",
        summary = "Runs inside ordinary Android app sandbox with no root or system signature."
    ),
    TIER_B_PRIVILEGED(
        code = "TIER B",
        label = "Privileged System Permission",
        summary = "Requires signature/privileged permission, system app placement, or user-granted special access."
    ),
    TIER_C_AOSP_KERNEL(
        code = "TIER C",
        label = "Custom AOSP / Linux Kernel",
        summary = "Requires AOSP framework modifications, init/sepolicy changes, or Linux kernel support."
    )
}

/**
 * Describes a single real or future capability row shown in module diagnostics and docs.
 */
data class CapabilityDescriptor(
    val name: String,
    val tier: CapabilityTier,
    val implemented: Boolean,
    val detail: String
)

enum class AppCategory(val displayName: String) {
    ALL("All"),
    COMMUNICATION("Social & Chat"),
    MEDIA("Media"),
    PRODUCTIVITY("Productivity"),
    GAMES("Games"),
    UTILITIES("Utilities"),
    SYSTEM("System"),
    SHOPPING("Shopping"),
    FINANCE("Finance"),
    OTHER("Other")
}

enum class DrawerSortMode(val displayName: String) {
    ALPHABETICAL("A–Z"),
    RECENT("Recent"),
    CATEGORY("Category")
}

enum class RenderProfile(val displayName: String, val description: String) {
    POWER_SAVER("Power Saver", "Minimizes blur/effects and favors 60 Hz frame pacing."),
    BALANCED("Balanced", "Adaptive animations with hardware layer caching."),
    HIGH_REFRESH("High Refresh", "Requests highest supported display refresh rate.")
}

enum class AccentPreset(val displayName: String, val primaryHex: Long, val secondaryHex: Long) {
    NOVA_CYAN("Nova Cyan", 0xFF00E5FF, 0xFF7C4DFF),
    ARCTIC_BLUE("Arctic Blue", 0xFF4FC3F7, 0xFF26C6DA),
    AURORA_MINT("Aurora Mint", 0xFF26F5C4, 0xFF00B8D4),
    SOLAR_AMBER("Solar Amber", 0xFFFFB74D, 0xFFFF7043),
    TITANIUM("Titanium", 0xFFCFD8DC, 0xFF78909C)
}

enum class GestureAction(val displayName: String) {
    NONE("None"),
    OPEN_DRAWER("Open App Drawer"),
    OPEN_QUICK_ACTIONS("Quick Actions Sheet"),
    EXPAND_NOTIFICATIONS("Attempt Notification Shade"),
    OPEN_SEARCH("Focus Search"),
    OPEN_SETTINGS("Open Settings"),
    OPEN_TELEMETRY("Open Performance Hub")
}

enum class IconShapeStyle(val displayName: String) {
    SQUIRCLE("Squircle"),
    CIRCLE("Circle"),
    ROUNDED("Rounded")
}

enum class ClockStyle(val displayName: String) {
    MINIMAL_24H("24-Hour Minimal"),
    MINIMAL_12H("12-Hour Minimal"),
    BOLD_STACKED("Stacked Bold")
}

/**
 * Immutable snapshot of user-configurable launcher preferences.
 */
data class LauncherConfig(
    // Appearance
    val amoledDark: Boolean = true,
    val accentPreset: AccentPreset = AccentPreset.NOVA_CYAN,
    val iconShape: IconShapeStyle = IconShapeStyle.SQUIRCLE,
    val iconSizeDp: Int = 52,
    val showHomeLabels: Boolean = true,
    val glassOpacity: Float = 0.72f,
    val wallpaperUri: String? = null,
    val wallpaperPresetIndex: Int = 0,
    val appTransitionDurationMs: Int = 1000,

    // Home Screen
    val homeColumns: Int = 4,
    val homeRows: Int = 5,
    val clockStyle: ClockStyle = ClockStyle.MINIMAL_24H,
    val showSeconds: Boolean = false,
    val showWeatherPlaceholder: Boolean = true,
    val weatherCityLabel: String = "Bengaluru (Demo)",
    val showSearchBar: Boolean = true,
    val showDock: Boolean = true,
    val dockMaxIcons: Int = 5,
    val swipeUpAction: GestureAction = GestureAction.OPEN_DRAWER,
    val swipeDownAction: GestureAction = GestureAction.OPEN_QUICK_ACTIONS,
    val pinnedHomePackages: List<String> = emptyList(),
    val dockPackages: List<String> = emptyList(),

    // App Drawer
    val drawerColumns: Int = 4,
    val drawerSortMode: DrawerSortMode = DrawerSortMode.ALPHABETICAL,
    val showDrawerCategories: Boolean = true,
    val showHiddenApps: Boolean = false,
    val autoCloseDrawerOnLaunch: Boolean = true,
    val hiddenPackages: Set<String> = emptySet(),
    val showOnlyImportedApps: Boolean = true,
    val importedPackages: Set<String> = emptySet(),

    // Virtual Hardware preferences
    val vramTargetGb: Int = 4,
    val vramCompressionEnabled: Boolean = true,
    val renderProfile: RenderProfile = RenderProfile.BALANCED,
    val backgroundOptimizationEnabled: Boolean = true,

    // Real device root access policy (never grants fake root on non-rooted devices)
    val rootAccessEnabled: Boolean = false
)
